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
        for (Step s : steps) {
            List<CompletableFuture<Void>> deps = new ArrayList<>();
            for (String need : s.needs()) if (done.containsKey(need)) deps.add(done.get(need));
            for (String b : blockers) deps.add(done.get(b));
            CompletableFuture<Void> f = CompletableFuture.allOf(deps.toArray(CompletableFuture[]::new))
                    .thenRunAsync(() -> exec(inc, s), pool);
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

    private void exec(Incident inc, Step s) {
        if (inc.cancelled) return;
        Instant start = Instant.now();
        RunState result;
        try {
            if (skip(inc, s.skipIf())) {
                result = RunState.SKIPPED;
                AgentLane lane = inc.lane(s.agent());
                if (lane.state() == RunState.WAITING)
                    inc.lane(new AgentLane(s.agent(), s.agent().label, RunState.SKIPPED, "이번 사고엔 해당 없음", lane.findings()));
            } else {
                AgentLane before = inc.lane(s.agent());
                inc.lane(new AgentLane(s.agent(), s.agent().label, RunState.RUNNING, before.headline(), before.findings()));
                inc.step(s.id(), RunState.RUNNING);
                onChange.accept(inc);
                long pause = stepDelayMs;
                if (pause > 0) try { Thread.sleep(pause); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                String headline = null;
                List<Finding> findings = new ArrayList<>(inc.lane(s.agent()).findings());
                for (String name : s.tools()) {
                    Tool t = tools.get(name);
                    if (t == null) throw new IllegalStateException("도구 없음: " + name);
                    Tool.Result r = t.run(inc);
                    if (r == null) continue;
                    if (r.headline() != null) { headline = r.headline(); inc.say(s.agent().name(), headline); } // 타임라인엔 코드가 만든 문장 그대로
                    for (Finding f : r.findings()) if (!findings.contains(f)) findings.add(f);
                }
                String template = headline;
                if (headline == null) headline = inc.lane(s.agent()).headline();
                inc.lane(new AgentLane(s.agent(), s.agent().label, RunState.DONE, headline, List.copyOf(findings)));
                result = RunState.DONE;
                // 설명 문장 다듬기는 뒤에서: 다음 단계가 Gemini 를 기다리지 않게 코드 문장으로 먼저 완료하고, 다듬은 문장이 오면 바꾼다
                if (template != null) polishLater(inc, s.agent(), template, List.copyOf(findings));
            }
        } catch (Throwable e) {
            log.warn("사고 {} 단계 {} 실패: {}", inc.id, s.id(), e.toString());
            result = RunState.FAILED;
            AgentLane lane = inc.lane(s.agent());
            inc.lane(new AgentLane(s.agent(), s.agent().label, RunState.FAILED, "확인하지 못했어요 · 다시 시도해 주세요", lane.findings()));
        }
        inc.step(s.id(), result);
        inc.stepLog.add(new Incident.StepLog(s.id(), s.agent(), result, start, Instant.now()));
        onChange.accept(inc);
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
