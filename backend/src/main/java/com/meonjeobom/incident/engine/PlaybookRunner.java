package com.meonjeobom.incident.engine;

import com.meonjeobom.incident.Incident;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.engine.Playbook.Step;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * 플레이북의 단계를 의존 순서대로, 겹칠 수 있는 단계는 동시에 돌린다.
 * - needs 가 모두 끝난(DONE·SKIPPED·FAILED) 단계만 시작한다.
 * - blocking 단계(첫 칸)가 끝나기 전엔 다른 단계를 시작하지 않는다.
 * - 한 단계가 실패해도 나머지는 계속한다.
 * 순서는 플레이북이 정한다. LLM은 순서를 정하지 않는다.
 */
public class PlaybookRunner {
    private static final Logger log = LoggerFactory.getLogger(PlaybookRunner.class);

    private final Map<String, Tool> tools;
    private final Consumer<Incident> onChange;
    private final Polisher polisher;
    private final ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();

    /** 도구가 만든 한 줄을 자연스러운 문장으로 다듬는다 (Gemini). 숫자는 바꾸지 못한다. 없으면 그대로 */
    public interface Polisher { String polish(Incident incident, AgentKind agent, String headline, List<Finding> findings); }

    /**
     * 선택 도구 고르기 (에이전트가 상황을 보고 도구를 고른다). 필수 도구는 늘 돌고, step.optional 가운데 무엇을 쓸지만 고른다.
     * null 을 돌려주면(키 없음·실패) 전부 쓴다. 후보 밖 이름은 버린다
     */
    public interface ToolPicker {
        record Pick(String tool, String why) {}
        List<Pick> pick(Incident incident, AgentKind agent, List<String> candidates);
    }

    private volatile ToolPicker picker = (i, a, c) -> null;
    public void picker(ToolPicker p) { this.picker = p == null ? (i, a, c) -> null : p; }

    public PlaybookRunner(Map<String, Tool> tools, Consumer<Incident> onChange, Polisher polisher) {
        this.tools = tools;
        this.onChange = onChange == null ? i -> {} : onChange;
        this.polisher = polisher == null ? (i, a, h, f) -> h : polisher;
    }

    /** event(OPEN, DISCHARGE, FOUND …)에 걸린 단계들을 돌린다. 돌아오는 future 는 전부 끝나면 완료 */
    public CompletableFuture<Void> run(Incident inc, Playbook pb, String event) {
        List<Step> steps = pb.stepsOn(event);
        Map<String, CompletableFuture<Void>> done = new LinkedHashMap<>();
        List<String> blockers = new ArrayList<>();
        for (Step s : steps) inc.step(s.id(), RunState.WAITING);
        // 이 사고의 플레이북에 아예 없는 에이전트는 처음부터 '해당 없음' (예: 심리고립의 비용)
        if (event.equals(Playbook.OPEN)) {
            for (AgentKind k : AgentKind.values()) {
                if (pb.steps().stream().noneMatch(x -> x.agent() == k) && inc.lane(k).state() == RunState.WAITING)
                    inc.lane(new AgentLane(k, k.label, RunState.SKIPPED, "이번 사고엔 해당 없음", List.of()));
            }
        }
        Map<String, Step> byId = new LinkedHashMap<>();
        pb.steps().forEach(x -> byId.put(x.id(), x));
        for (Step s : steps) {
            List<String> from = s.needs().stream().map(byId::get).filter(java.util.Objects::nonNull).map(x -> x.agent().label).distinct().toList();
            List<CompletableFuture<Void>> deps = new ArrayList<>();
            for (String need : s.needs()) if (done.containsKey(need)) deps.add(done.get(need));
            for (String b : blockers) deps.add(done.get(b));
            CompletableFuture<Void> f = CompletableFuture.allOf(deps.toArray(CompletableFuture[]::new))
                    .thenRunAsync(() -> exec(inc, s, from), pool);
            done.put(s.id(), f);
            if (s.blocking()) blockers.add(s.id());
        }
        return CompletableFuture.allOf(done.values().toArray(CompletableFuture[]::new));
    }

    private void polishLater(Incident inc, AgentKind agent, String template, List<Finding> findings) {
        pool.submit(() -> {
            String better;
            try { better = polisher.polish(inc, agent, template, findings); } catch (RuntimeException e) { return; }
            if (better == null || better.equals(template) || inc.cancelled) return;
            synchronized (inc) {
                AgentLane cur = inc.lane(agent);
                if (cur.state() != RunState.DONE || !template.equals(cur.headline())) return; // 그사이 다른 단계가 덮었으면 두기
                inc.lane(new AgentLane(agent, cur.label(), RunState.DONE, better, cur.findings()));
            }
            onChange.accept(inc);
        });
    }

    /** 시연용: 단계마다 잠깐 '진행 중'으로 두어 화면에서 차례로 켜지는 게 보이게 (평소 0) */
    private volatile long stepDelayMs = 0;
    public void stepDelay(long ms) { this.stepDelayMs = Math.max(0, ms); }
    public long stepDelay() { return stepDelayMs; }

    /** 도구 이름 → 생각 흐름에 보일 말 */
    static final Map<String, String> TOOL_NAMES = Map.ofEntries(
            Map.entry("nearestEr", "가까운 응급실 + 실시간 병상"), Map.entry("nearestFire", "가까운 119안전센터"), Map.entry("nearestPolice", "가까운 지구대"),
            Map.entry("safe182Count", "실종경보 건수"), Map.entry("dementiaCenter", "치매안심센터"), Map.entry("contactLadder", "연락 사다리"),
            Map.entry("matchCoverages", "보험 보장 확인"), Map.entry("estimateCost", "비용 계산 (규칙표)"), Map.entry("supportPrograms", "지원 제도 판별"),
            Map.entry("ltcGrade", "장기요양 등급"), Map.entry("compareHospitals", "입원 병원 비교"), Map.entry("durElderly", "약 점검 (DUR)"),
            Map.entry("homecareCenters", "재택의료센터"), Map.entry("rehabPlan", "재활 기관 연결"), Map.entry("detectConflicts", "에이전트 의견 충돌 찾기"),
            Map.entry("makeRoles", "가족 역할 나누기"), Map.entry("makeDecisions", "결정 카드 만들기"), Map.entry("makeDeadlines", "마감 정리"),
            Map.entry("homeHazards", "집 낙상 위험"), Map.entry("accidentSpots", "보행사고 잦은 곳"), Map.entry("nextEntrance", "다음 사고 연결"),
            Map.entry("missingPrevent", "실종 예방"), Map.entry("coldShelter", "한파쉼터"), Map.entry("recoveryWatch", "회복 경과 지켜보기"),
            Map.entry("draftForms", "신청서 초안"), Map.entry("detectSignal", "감지 보고 (무엇을 어디서 감지했나)"),
            Map.entry("erMedNote", "응급실에 알릴 약 (DUR)"), Map.entry("cognitiveNow", "지금 판단 (섬망·치매)"),
            Map.entry("caregiverPlan", "간병 길 (간호·간병통합·긴급돌봄·개인 간병인)"),
            Map.entry("painRecheck", "'아파요' 다시 보기"), Map.entry("lastLocation", "마지막 위치 (위치 공유, 가족만)"), Map.entry("missingSheet", "112 신고 정보 한 장 · 실종경보 확인"), Map.entry("wanderCost", "배회감지기·통신비 (복지용구 대여금액)"), Map.entry("customCare", "노인맞춤돌봄 신청 준비 (주민센터 · 담당 기관)"), Map.entry("searchSummary", "수색 현황 브리핑 요약"), Map.entry("isolationWatch", "안부 주의 기준 (동네 위험도 · 생활 신호)"), Map.entry("socialMatch", "가까운 복지관 · 경로당 맞춤 연결 (봄이가 여쭤봄)"),
            Map.entry("cctvCenter", "구 통합관제센터 CCTV"),
            Map.entry("dementiaCost", "치매 검사비·치료관리비 지원"), Map.entry("brainPlan", "두뇌 체조 (점수 추세)"), Map.entry("voucherGuide", "고립 예방 정부 지원"), Map.entry("socialPrograms", "고립·안부·마음건강 프로그램"),
            Map.entry("afterFoundCare", "찾은 뒤 마음 돌보기"), Map.entry("shareGuide", "대처법 형제 공유"), Map.entry("hyodoPlan", "효도 알림"), Map.entry("followUpRole", "역할 하나 더"));

    private void exec(Incident inc, Step s, List<String> from) {
        if (inc.cancelled) return;
        String who = s.agent().label + " 에이전트";
        Instant start = Instant.now();
        RunState result;
        try {
            if (skip(inc, s.skipIf())) {
                result = RunState.SKIPPED;
                inc.trace(who, "SKIP", "이번 사고엔 해당 없음");
                AgentLane lane = inc.lane(s.agent());
                if (lane.state() == RunState.WAITING)
                    inc.lane(new AgentLane(s.agent(), s.agent().label, RunState.SKIPPED, "이번 사고엔 해당 없음", lane.findings()));
            } else {
                AgentLane before = inc.lane(s.agent());
                inc.lane(new AgentLane(s.agent(), s.agent().label, RunState.RUNNING, before.headline(), before.findings()));
                inc.step(s.id(), RunState.RUNNING);
                inc.trace(who, "CALL", from.isEmpty() ? "총괄이 대응 순서대로 호출" : String.join("·", from) + " 결과를 받아 시작");
                onChange.accept(inc);
                long pause = stepDelayMs;
                if (pause > 0) try { Thread.sleep(pause); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                String headline = null;
                List<Finding> findings = new ArrayList<>(inc.lane(s.agent()).findings());
                List<String> use = choose(inc, s, who);
                for (String name : use) {
                    Tool t = tools.get(name);
                    if (t == null) throw new IllegalStateException("도구 없음: " + name);
                    long t0 = System.nanoTime();
                    Tool.Result r = t.run(inc);
                    if (r == null) continue;
                    String src = r.findings().stream().map(f -> f.source() == null ? null : f.source().label()).filter(java.util.Objects::nonNull)
                            .map(l -> l.split(" · ")[0]).distinct().limit(2).reduce((a, b) -> a + ", " + b).orElse(null);
                    inc.trace(who, "TOOL", TOOL_NAMES.getOrDefault(name, name) + (src == null ? "" : " ← " + src)
                            + (r.findings().isEmpty() ? "" : " · " + r.findings().size() + "건") + " · " + Math.max(1, (System.nanoTime() - t0) / 1_000_000) + "ms");
                    if (r.headline() != null) { headline = r.headline(); inc.say(s.agent().name(), headline); } // 타임라인엔 코드가 만든 문장 그대로
                    for (Finding f : r.findings()) if (!findings.contains(f)) findings.add(f);
                }
                String template = headline;
                if (headline == null) headline = inc.lane(s.agent()).headline();
                inc.lane(new AgentLane(s.agent(), s.agent().label, RunState.DONE, headline, List.copyOf(findings)));
                result = RunState.DONE;
                // 비용 결과는 금액이 들어 있어 생각 흐름(관제에도 감)에는 쓰지 않는다
                inc.trace(who, "DONE", s.agent() == AgentKind.COST ? "계산 끝 · 금액은 가족에게만" : template == null ? "끝" : template);
                // 설명 문장 다듬기는 뒤에서: 다음 단계가 Gemini 를 기다리지 않게 코드 문장으로 먼저 완료하고, 다듬은 문장이 오면 바꾼다
                if (template != null) polishLater(inc, s.agent(), template, List.copyOf(findings));
            }
        } catch (Throwable e) {
            log.warn("사고 {} 단계 {} 실패: {}", inc.id, s.id(), e.toString());
            result = RunState.FAILED;
            AgentLane lane = inc.lane(s.agent());
            inc.lane(new AgentLane(s.agent(), s.agent().label, RunState.FAILED, "확인하지 못했어요 · 다시 시도해 주세요", lane.findings()));
            inc.trace(who, "DONE", "확인하지 못함 · 다음 단계는 그대로 진행");
        }
        inc.step(s.id(), result);
        inc.stepLog.add(new Incident.StepLog(s.id(), s.agent(), result, start, Instant.now()));
        onChange.accept(inc);
    }

    /** 필수 도구 + (에이전트가 고른) 선택 도구. 고른 이유는 생각 흐름에 PICK 으로 남긴다 */
    private List<String> choose(Incident inc, Step s, String who) {
        List<String> optional = s.optional().stream().filter(s.tools()::contains).toList();
        if (optional.isEmpty()) return s.tools();
        List<ToolPicker.Pick> picks;
        try { picks = picker.pick(inc, s.agent(), optional); } catch (RuntimeException e) { picks = null; }
        List<ToolPicker.Pick> valid = picks == null ? List.of() : picks.stream().filter(p -> p != null && optional.contains(p.tool())).toList();
        if (valid.isEmpty()) {
            inc.trace(who, "PICK", "선택 도구 " + optional.size() + "개 모두 씀 (AI 선택 없음)");
            return s.tools();
        }
        Set<String> keep = new HashSet<>();
        for (ToolPicker.Pick p : valid) {
            keep.add(p.tool());
            inc.trace(who, "PICK", "Gemini가 고름: " + TOOL_NAMES.getOrDefault(p.tool(), p.tool()) + (p.why() == null || p.why().isBlank() ? "" : " · " + p.why()));
        }
        List<String> dropped = optional.stream().filter(t -> !keep.contains(t)).map(t -> TOOL_NAMES.getOrDefault(t, t)).toList();
        if (!dropped.isEmpty()) inc.trace(who, "PICK", "이번엔 안 씀: " + String.join(", ", dropped));
        return s.tools().stream().filter(t -> !optional.contains(t) || keep.contains(t)).toList();
    }

    /** 지원하는 식: admitted · !admitted · !consent.insurance · !consent.health · type == X · type != X */
    static boolean skip(Incident inc, String expr) {
        if (expr == null || expr.isBlank()) return false;
        String e = expr.trim();
        if (e.startsWith("!")) return !truth(inc, e.substring(1).trim());
        if (e.contains("==")) { String[] p = e.split("=="); return inc.type().name().equals(p[1].trim()); }
        if (e.contains("!=")) { String[] p = e.split("!="); return !inc.type().name().equals(p[1].trim()); }
        return truth(inc, e);
    }

    private static boolean truth(Incident inc, String name) {
        return switch (name) {
            case "admitted" -> inc.admitted();
            case "consent.insurance" -> inc.consent.insurance();
            case "consent.health" -> inc.consent.health();
            default -> throw new IllegalArgumentException("모르는 skipIf: " + name);
        };
    }
}
