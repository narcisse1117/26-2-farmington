package com.meonjeobom.incident;

import com.meonjeobom.care.CareException;
import com.meonjeobom.event.SseHub;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.IncidentViews.SeniorIncidentView;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.calc.SplitCalculator;
import com.meonjeobom.incident.data.Profiles;
import com.meonjeobom.incident.engine.Playbook;
import com.meonjeobom.incident.engine.PlaybookRunner;
import com.meonjeobom.incident.engine.Tool;
import com.meonjeobom.incident.llm.Explainer;
import com.meonjeobom.incident.llm.TypeClassifier;
import com.meonjeobom.incident.tool.ToolBox;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/** 사고 대응 (v2). 사고 건은 메모리에 둔다 (서버를 다시 켜면 처음 상태) */
@Service
public class IncidentService {
    private final Profiles profiles;
    private final SseHub sse;
    private final TypeClassifier classifier;
    private final PlaybookRunner runner;
    private final ToolBox tools;
    private final com.meonjeobom.incident.llm.MediatorAI mediatorAI;
    private final Explainer explainer;
    private final Map<Long, Incident> incidents = new ConcurrentHashMap<>();
    private final Map<Long, CompletableFuture<Void>> running = new ConcurrentHashMap<>();
    private final AtomicLong seq = new AtomicLong();
    @org.springframework.beans.factory.annotation.Autowired private com.meonjeobom.state.StateStore store;
    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.push.Notifier notifier;

    /** 시연용: 가족 한 명만 투표해도 정한다. 끄면(INCIDENT_ONE_VOTE=false) 모두 같은 안을 골라야 정해진다 */
    @org.springframework.beans.factory.annotation.Value("${incident.one-vote:true}") private boolean oneVote = true;

    public IncidentService(Profiles profiles, SseHub sse, ToolBox tools, Explainer explainer, TypeClassifier classifier,
                           com.meonjeobom.incident.llm.MediatorAI mediatorAI) {
        this.mediatorAI = mediatorAI;
        this.explainer = explainer;
        this.profiles = profiles;
        this.sse = sse;
        this.classifier = classifier;
        this.tools = tools;
        this.runner = new PlaybookRunner(tools.all(), this::changed, explainer);
        this.runner.picker(new com.meonjeobom.incident.llm.ToolPickerAI(explainer)); // 예방 단계의 선택 도구는 Gemini가 고른다 (없으면 전부)
    }

    private void changed(Incident inc) {
        sse.broadcast("change", Map.of("incidentId", inc.id, "seniorId", inc.senior.id()));
        if (store != null) store.mark("incidents", this::snapshot);
        if (notifier != null) notifier.scan(inc);
    }

    // ---------- 저장·복원 ----------

    private List<Incident.Saved> snapshot() {
        return incidents.values().stream().sorted(Comparator.comparingLong(i -> i.id)).map(Incident::save).toList();
    }

    /** 서버가 켜지면 저장해 둔 사고를 되살린다 (돌던 에이전트 단계는 끝난 것으로 본다) */
    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    public void restore() {
        if (store == null) return;
        store.load("incidents").ifPresent(node -> {
            try {
                List<Incident.Saved> list = store.json().convertValue(node, new com.fasterxml.jackson.core.type.TypeReference<List<Incident.Saved>>() {});
                for (Incident.Saved s : list) {
                    Incident inc = Incident.restore(s, store.json());
                    incidents.put(inc.id, inc);
                    seq.accumulateAndGet(inc.id, Math::max);
                    if (notifier != null) notifier.restored(inc);
                }
                if (!list.isEmpty()) org.slf4j.LoggerFactory.getLogger(IncidentService.class).info("저장해 둔 사고 {}건을 되살렸어요", list.size());
            } catch (RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(IncidentService.class).warn("저장해 둔 사고를 되살리지 못함 → 빈 상태로 시작: {}", e.toString());
            }
        });
    }

    // ---------- 열기 ----------

    /** 자녀 '사고 났어요'. type 이 없으면 메모에서 사고 종류를 읽는다 (입구 버튼이 있으면 버튼이 우선) */
    public IncidentView open(long seniorId, long guardianId, IncidentType type, String note, String hospital) {
        if (type != null) return view(openInternal(seniorId, guardianId, type, note, hospital, "자녀가 '" + type.label + "' 입구를 골랐어요"));
        var r = classifier.explain(note);
        return view(openInternal(seniorId, guardianId, r.type(), note, hospital, "자녀가 남긴 메모를 " + r.how() + " 읽고 " + Ko.ro(r.type().label) + " 분류했어요"));
    }

    /** 부모님 '도와주세요' → ACUTE 로 열린다 (이미 열려 있으면 그대로). 자녀가 종류를 바꿀 수 있다 */
    public void openFromSos(long seniorId) {
        if (openOf(seniorId).isPresent()) return;
        try { openInternal(seniorId, 0, IncidentType.ACUTE, "부모님이 '도와주세요'를 누르셨어요", null, "부모님 '도와주세요' → 급성통증으로 먼저 시작 (가족이 종류를 바꿀 수 있어요)"); }
        catch (RuntimeException e) { /* 등록 안 된 가구 등: SOS 자체는 계속 */ }
    }

    public static final String CALL_WATCH = "안부전화 에이전트";
    /** 생각 흐름의 총괄: AI가 아니라 플레이북 순서를 따르는 코드 (심사·관제에서 오해 없게 그대로 적는다) */
    public static final String ORCH = "총괄 (대응 순서 · 코드)";

    /** 단계마다 '진행 중'으로 머무는 시간 (시연용, 평소 0). INCIDENT_STEP_DELAY_MS 로도 켤 수 있다 */
    private long baseStepDelay = 0;
    @org.springframework.beans.factory.annotation.Value("${incident.step-delay-ms:0}")
    void setBaseStepDelay(long ms) { baseStepDelay = ms; runner.stepDelay(ms); }
    public void stepDelay(long ms) { runner.stepDelay(Math.max(ms, baseStepDelay)); }
    public void stepDelayReset() { runner.stepDelay(baseStepDelay); }

    /**
     * 안부전화 에이전트가 응급 신호를 들으면 사람이 누르기 전에 급성통증으로 연다 (가족이 종류를 바꿀 수 있다).
     * 이미 열린 사고가 있으면 새로 열지 않고 경고만 붙인다. 돌려주는 값: 사고 번호
     */
    public long openFromCall(long seniorId, Warning w, String said) { return openFromCall(seniorId, IncidentType.ACUTE, w, said); }

    /** 안부전화 에이전트가 분별한 사고 종류로 연다 (계획서 5대 사고) */
    public long openFromCall(long seniorId, IncidentType type, Warning w, String said) {
        Optional<Incident> open = openOf(seniorId);
        String via = w.via() == null ? "AI 안부전화" : w.via();
        String sig = "EMERGENCY".equals(w.level()) ? "응급 위험 신호" : "위험 신호";
        Incident inc = open.orElseGet(() -> openInternal(seniorId, Incident.CALL_AGENT, type, via + ": " + String.join(", ", w.signs()), null,
                via + " → " + sig + " → " + Ko.ro(type.label) + " 먼저 시작 (가족이 종류를 바꿀 수 있어요)", Map.of("warning", w)));
        // 이미 열린 비입원 사고(심리고립·인지장애·실종) 중에 응급 신호가 오면: 예방 에이전트가 사람 없이 응급 플레이북으로 다시 짠다
        if (open.isPresent() && "EMERGENCY".equals(w.level()) && type.admitted && !inc.type().admitted && !inc.admitted())
            inc = escalate(inc, type, w, via + "에서 응급 위험 신호");
        inc.memo("warning", w);
        inc.say(CALL_WATCH, said);
        int ai = w.aiSigns() == null ? 0 : w.aiSigns().size();
        inc.trace(w.at() == null ? java.time.LocalDateTime.now() : w.at().minusNanos(1_000_000), CALL_WATCH, "HEARD",
                via + "에서 들은 말 → 단서 " + w.signs().size() + "개" + (ai > 0 ? " (Gemini가 근거 구절과 함께 " + ai + "개 보탬)" : "")
                        + " → 코드 규칙 판정: " + ("EMERGENCY".equals(w.level()) ? "응급" : "진료 권함") + " · " + type.label);
        if (open.isPresent() && inc == open.get()) Orchestrator.event(inc, via + "에서 " + sig + " → 경고를 붙임");
        changed(inc);
        return inc.id;
    }

    /** 예방 에이전트가 종류를 바꿔 새로 짠다 (가족이 바꾸는 changeType 과 같지만 기록을 이어 붙이고, 누가 왜 바꿨는지 남긴다) */
    private synchronized Incident escalate(Incident old, IncidentType type, Warning w, String reason) {
        old.cancelled = true;
        running.put(old.id, CompletableFuture.completedFuture(null));
        Incident inc = new Incident(old.id, type, old.senior, old.family, old.openedById, old.note, old.hospital(), old.consent, old.health, old.policies);
        inc.carryHistory(old);
        if (notifier != null) notifier.restored(inc); // 이어 붙인 옛 기록을 다시 푸시하지 않게
        incidents.put(inc.id, inc);
        Orchestrator.carry(old, inc);
        inc.memo("warning", w);
        Orchestrator.event(inc, "예방 에이전트: " + reason + " → " + old.type().label + "에서 " + Ko.ro(type.label) + " 사람 없이 다시 짬");
        inc.trace("예방 에이전트", "HANDOFF", reason + " → " + old.type().label + " 대응을 멈추고 " + type.label + " 대응 순서로 처음부터 (가족이 되돌릴 수 있어요)");
        inc.say(AgentKind.PREVENT.name(), reason + "를 들어 " + old.type().label + " 대응을 " + Ko.ro(type.label) + " 바꿨어요 · 가족이 되돌릴 수 있어요");
        start(inc, Playbook.OPEN);
        return inc;
    }

    /**
     * 에이전트가 낸 이벤트로 다른 에이전트들이 사람 없이 다시 움직인다 (계획서: 한 에이전트의 결과가 다른 에이전트의 입력이 되어 스스로 대응을 고침).
     * 예: 예방 에이전트가 '아파요' 2일 → PAIN → 치료·회복이 외래 앞당기기·약 점검, 중재가 역할 하나 더. 플레이북 replanOn 에 없는 이벤트는 무시
     */
    public void agentEvent(long incidentId, AgentKind from, String event, String reason) {
        Incident inc = incidents.get(incidentId);
        if (inc == null || inc.stage() == Stage.CLOSED) return;
        if (!Playbook.load(inc.type()).replanOn().contains(event)) return;
        inc.memo("event", event);
        Orchestrator.event(inc, from.label + " 에이전트: " + reason + " → " + Orchestrator.whenLabel(event) + " 단계를 사람 없이 다시 부름");
        inc.trace(from.label + " 에이전트", "HANDOFF", reason + " → 다른 에이전트를 다시 부름");
        inc.say(from.name(), reason + " · 다른 에이전트를 다시 불렀어요");
        start(inc, event);
        changed(inc);
    }

    /**
     * 효도 알림 (계획서 표 8 ⑤ 중재): 심리고립 대응 중이면 매일 19시에 그날 당번 자녀에게 '안부 전화 드릴 차례' 푸시.
     * 당번은 형제가 날마다 돌아가며. 시연에서는 관제 버튼으로 바로 보낸다. 돌려주는 값: 보낸 건수
     */
    @org.springframework.scheduling.annotation.Scheduled(cron = "${incident.hyodo-cron:0 0 19 * * *}", zone = "Asia/Seoul")
    public int hyodoNow() {
        int n = 0;
        for (Incident inc : incidents.values()) {
            if (inc.type() != IncidentType.ISOLATION || inc.stage() == Stage.CLOSED || inc.memo("hyodo") == null || inc.family.isEmpty()) continue;
            Guardian g = inc.family.get(java.time.LocalDate.now().getDayOfYear() % inc.family.size());
            if (notifier != null) notifier.direct(List.of(g.id()), inc.senior.name() + " · 효도 알림",
                    "오늘은 " + g.name() + "님이 안부 전화 드릴 차례예요 · 3분이면 충분해요", "hyodo-" + inc.id, Map.of("kind", "INCIDENT", "incidentId", String.valueOf(inc.id)));
            inc.trace("중재 에이전트", "DONE", "효도 알림 · 오늘 당번 " + g.name() + "에게 보냄");
            inc.memo("hyodoLast", g.name() + "|" + java.time.LocalDate.now());
            changed(inc);
            n++;
        }
        return n;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.location.LocationService location;

    /**
     * 위치 공유의 평소 범위 이탈 (규칙, 예측 AI 아님). HIGH(밤에 범위 밖·범위의 3배 밖)는 실종 대응을 먼저 열고,
     * WATCH(낮에 범위 밖에서 계속 멀어짐)는 위치를 볼 수 있는 자녀에게만 알린다. 이미 열린 사고가 있으면 생각 흐름에만 남긴다
     */
    @org.springframework.context.event.EventListener
    public void onWander(com.meonjeobom.location.LocationService.WanderEvent e) {
        Optional<Incident> open = openOf(e.seniorId());
        if (open.isPresent()) {
            open.get().trace("예방 에이전트", "HEARD", "위치 공유 → " + e.reason());
            changed(open.get());
            return;
        }
        if ("HIGH".equals(e.level())) {
            try {
                openInternal(e.seniorId(), Incident.LOCATION_AGENT, IncidentType.MISSING, "위치 공유: " + e.reason(), null,
                        "위치 공유 → 평소 범위 이탈(규칙) → 예방 에이전트가 실종 대응 먼저 (가족이 닫을 수 있어요)",
                        Map.of("wander", e.reason() + "|" + e.basis()));
            } catch (RuntimeException ex) { /* 등록 안 된 가구 */ }
            return;
        }
        if (notifier != null && location != null)
            notifier.direct(location.viewers(e.seniorId()), profiles.senior(e.seniorId()).name() + " · 평소 동선 벗어남", e.reason() + " · 전화해 보세요",
                    "wander-" + e.seniorId(), Map.of("kind", "LOCATION", "seniorId", String.valueOf(e.seniorId())));
    }

    /** 안부전화 무응답이면 서버가 심리고립으로 연다 (사람이 열지 않는다). 이미 열린 사고가 있으면 그대로 둔다 */
    @org.springframework.context.event.EventListener
    public void onNoAnswer(com.meonjeobom.care.CareService.NoAnswerEvent e) {
        if (openOf(e.seniorId()).isPresent()) return;
        try { openInternal(e.seniorId(), 0, IncidentType.ISOLATION, "AI 안부전화를 받지 않으세요", null, "AI 안부전화 무응답 + 다른 생존 신호 없음 → 예방 에이전트가 심리고립 대응을 열었어요"); }
        catch (RuntimeException ex) { /* 등록 안 된 가구: 확인 건(v1)만 열린다 */ }
    }

    private Incident openInternal(long seniorId, long guardianId, IncidentType type, String note, String hospital, String trigger) {
        return openInternal(seniorId, guardianId, type, note, hospital, trigger, Map.of());
    }

    /** memos: 에이전트가 시작하기 전에 공유 상태에 먼저 놓을 것 (예: 안부전화 경고 → 예방 에이전트의 감지 단계가 읽는다) */
    private Incident openInternal(long seniorId, long guardianId, IncidentType type, String note, String hospital, String trigger,
                                  Map<String, Object> memos) {
        // 가구 정보는 사고 잠금 밖에서 먼저 읽는다: 돌봄(CareService) 잠금 → 사고 잠금 순서와 반대로 잡혀 서로 기다리는 일(교착)을 막는다
        List<Guardian> family = profiles.family(seniorId);
        if (guardianId > 0 && family.stream().noneMatch(g -> g.id() == guardianId)) throw new CareException("이 가구의 자녀가 아님: " + guardianId);
        SeniorInfo senior = profiles.senior(seniorId);
        Consent consent = profiles.consent(seniorId);
        Health health = profiles.healthOrEmpty(seniorId);
        List<Policy> policies = profiles.policiesOrEmpty(seniorId);
        synchronized (this) {
            return openLocked(seniorId, guardianId, type, note, hospital, trigger, memos, family, senior, consent, health, policies);
        }
    }

    private Incident openLocked(long seniorId, long guardianId, IncidentType type, String note, String hospital, String trigger, Map<String, Object> memos,
                                List<Guardian> family, SeniorInfo senior, Consent consent, Health health, List<Policy> policies) {
        Optional<Incident> open = openOf(seniorId);
        if (open.isPresent()) throw new IncidentException("진행 중인 사고가 있습니다", open.get().id);
        Incident inc = new Incident(seq.incrementAndGet(), type, senior, family, guardianId,
                note == null ? "" : note, blankToNull(hospital), consent, health, policies);
        memos.forEach(inc::memo);
        incidents.put(inc.id, inc);
        inc.say(guardianId <= 0 ? inc.openedBy : inc.nameOf(guardianId), type.label + " 사고 대응을 열었어요");
        Orchestrator.trigger(inc, trigger);
        inc.trace(ORCH, "START", trigger);
        start(inc, Playbook.OPEN);
        return inc;
    }

    private void start(Incident inc, String event) {
        Playbook pb = Playbook.load(inc.type());
        var steps = pb.stepsOn(event);
        if (!steps.isEmpty()) Orchestrator.event(inc, Orchestrator.whenLabel(event) + " → " + pb.label() + " " + steps.size() + "단계 계획 · "
                + String.join("·", steps.stream().map(s -> s.agent().label).distinct().toList()));
        if (!steps.isEmpty()) inc.trace(ORCH, "PLAN", pb.label() + " 대응 순서 · " + Orchestrator.whenLabel(event) + " " + steps.size() + "단계 · "
                + String.join(" → ", steps.stream().map(s -> s.agent().label).distinct().toList()));
        inc.memo("firstTitle", pb.first());
        if (event.equals(Playbook.OPEN)) inc.stage(Stage.FIRST);
        CompletableFuture<Void> prev = running.getOrDefault(inc.id, CompletableFuture.completedFuture(null));
        CompletableFuture<Void> f = prev.handle((x, e) -> null).thenCompose(x -> {
            if (event.equals(Playbook.OPEN)) inc.stage(Stage.PLANNING);
            return runner.run(inc, pb, event);
        }).thenRun(() -> {
            if (inc.stage() == Stage.PLANNING) inc.stage(inc.admitted() ? Stage.CARE : Stage.DECIDING);
            changed(inc);
        });
        running.put(inc.id, f);
    }

    /** 중재 AI 판단이 끝날 때까지 (최대 20초) 기다린다. 시연 재생용 */
    public void awaitMediator(long incidentId) {
        for (int i = 0; i < 100; i++) {
            Incident inc = incidents.get(incidentId);
            if (inc == null || inc.lane(AgentKind.MEDIATOR).state() != RunState.RUNNING) return;
            try { Thread.sleep(200); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
        }
    }

    /** 에이전트가 다 끝날 때까지 기다린다 (테스트·시연 재생용) */
    public void await(long incidentId) {
        try { running.getOrDefault(incidentId, CompletableFuture.completedFuture(null)).get(60, TimeUnit.SECONDS); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        catch (ExecutionException | TimeoutException e) { throw new IllegalStateException("에이전트가 끝나지 않음", e); }
    }

    // ---------- 읽기 ----------

    public Optional<Incident> openOf(long seniorId) {
        return incidents.values().stream().filter(i -> i.senior.id() == seniorId && i.stage() != Stage.CLOSED)
                .max(Comparator.comparingLong(i -> i.id));
    }

    /** 사고 밖 서비스(노인맞춤돌봄 등)가 사고를 읽고 고친다. 끝나면 화면·저장·알림에 알린다 */
    public <T> T update(long incidentId, java.util.function.Function<Incident, T> fn) {
        Incident inc = inc(incidentId);
        T out;
        synchronized (inc) { out = fn.apply(inc); }
        changed(inc);
        return out;
    }

    public Optional<IncidentView> openView(long seniorId) { return openOf(seniorId).map(this::view); }
    public Optional<SeniorIncidentView> seniorView(long seniorId) { return openOf(seniorId).map(IncidentViews::senior); }
    public IncidentView view(long incidentId) { return view(inc(incidentId)); }

    /** 부모님 등록 해제: 그 부모님의 사고를 모두 지운다 (진행 중이면 멈춤) */
    public synchronized int forgetSenior(long seniorId) {
        List<Incident> gone = incidents.values().stream().filter(i -> i.senior.id() == seniorId).toList();
        for (Incident i : gone) {
            i.cancelled = true;
            incidents.remove(i.id);
            running.remove(i.id);
        }
        if (!gone.isEmpty() && store != null) store.mark("incidents", this::snapshot);
        return gone.size();
    }

    /** 보관 기한: 마친 사고 가운데 마지막 기록이 cutoff 보다 오래된 것을 지운다 */
    public synchronized int purgeClosedBefore(java.time.LocalDateTime cutoff) {
        List<Incident> old = incidents.values().stream().filter(i -> i.stage() == Stage.CLOSED).filter(i -> {
            List<TimelineItem> t = i.timeline();
            java.time.LocalDateTime last = t.isEmpty() ? i.openedAt : t.get(t.size() - 1).at();
            return last.isBefore(cutoff);
        }).toList();
        old.forEach(i -> { incidents.remove(i.id); running.remove(i.id); });
        if (!old.isEmpty() && store != null) store.mark("incidents", this::snapshot);
        return old.size();
    }

    @org.springframework.beans.factory.annotation.Value("${retention.closed-incident-days:90}") private int closedDays = 90;

    @org.springframework.scheduling.annotation.Scheduled(cron = "0 30 4 * * *")
    public void retention() {
        int n = purgeClosedBefore(java.time.LocalDateTime.now().minusDays(closedDays));
        if (n > 0) org.slf4j.LoggerFactory.getLogger(IncidentService.class).info("보관 기한({}일)이 지난 마친 사고 {}건을 지웠어요", closedDays, n);
    }

    /** 행정 에이전트의 신청서 초안 (자녀 앱) */
    public List<AdminForms.FormView> forms(long incidentId) {
        Incident inc = inc(incidentId);
        List<AdminForms.FormView> out = AdminForms.build(inc, explainer);
        if (store != null) store.mark("incidents", this::snapshot); // 다듬은 사유를 저장해 다시 묻지 않게
        return out;
    }

    /** 가족이 신청서를 냈다고 누름 → 진행 기록에 남는다 */
    public List<AdminForms.FormView> formSubmitted(long incidentId, long guardianId, String formId) {
        Incident inc = inc(incidentId);
        Guardian g = member(inc, guardianId);
        String name = AdminForms.submit(inc, formId, g.name());
        inc.say(g.name(), "'" + name + "' 신청서를 냈어요");
        changed(inc);
        return AdminForms.build(inc, explainer);
    }

    /** 가족이 승인 → 행정 에이전트가 대신 보냄 (시연: 실제 기관에는 안 나감). 진행 기록과 생각 흐름에 남는다 */
    public List<AdminForms.FormView> formApproved(long incidentId, long guardianId, String formId) {
        Incident inc = inc(incidentId);
        Guardian g = member(inc, guardianId);
        String[] r = AdminForms.approve(inc, formId, g.name());
        inc.say(g.name(), "'" + r[0] + "' 신청을 맡겼어요");
        inc.say(AgentKind.ADMIN.name(), "'" + r[0] + "' 신청서를 " + r[2].split(" ")[0] + " 앞으로 대신 보냈어요 · 접수번호 " + r[1] + " (시연: 실제 기관에는 안 나가요)");
        inc.trace("행정 에이전트", "DONE", "가족 승인 → '" + r[0] + "' 대행 전송 (시연)");
        changed(inc);
        return AdminForms.build(inc, explainer);
    }

    /** 완료 보고서 (계획서: "예상 의료비 영수증 및 국가 보조금 신청 완료 보고서", "객관적 비용 분담 리포트"). 숫자는 코드가 계산한 그대로 */
    public IncidentReport.Report report(long incidentId, long guardianId) {
        Incident inc = inc(incidentId);
        member(inc, guardianId);
        return IncidentReport.of(view(inc), AdminForms.build(inc, null));
    }

    /** 에이전트 말을 사고 기록에 더한다 (사고 밖에서 생긴 일: 회복 기록 등) */
    public void agentSay(long incidentId, String agent, String text) {
        Incident inc = incidents.get(incidentId);
        if (inc == null) return;
        inc.say(agent, text);
        changed(inc);
    }

    /** 권한 검사용: 사고의 부모님. 없는 사고면 빈 값 */
    public Optional<Long> seniorOf(long incidentId) {
        Incident i = incidents.get(incidentId);
        return i == null ? Optional.empty() : Optional.of(i.senior.id());
    }
    /** 관제(구청)용: 돈·보험·건강 정보·결정 카드는 뺀다. 무엇이 진행 중인지만 보인다 */
    public List<IncidentView> allForOps() {
        return all().stream().map(v -> new IncidentView(v.incidentId(), v.seniorId(), v.seniorName(), v.type(), v.typeLabel(), v.admitted(), v.stage(),
                v.running(), v.openedAt(), v.openedBy(), null, v.hospital(), v.dischargeDate(), opsFirst(v.first()), opsLanes(v.agents()), null, opsRoles(v.roles()), List.of(),
                v.deadlines(), null, opsFamily(v.family()), v.timeline().stream().map(IncidentService::opsLine).toList(), opsOrchestrator(v.orchestrator()),
                IncidentViews.opsWarning(v.warning()), IncidentViews.opsRehab(v.rehab()), opsTrace(v.trace()))).toList();
    }
    public Map<String, Object> agentsForOps(long incidentId) {
        Incident i = inc(incidentId);
        return Map.of("incidentId", i.id, "type", i.type().name(), "agents", opsLanes(i.lanes()), "steps", i.stepLog);
    }

    private static final String FAMILY_ONLY = "(가족에게만 보이는 내용)";

    /** 관제: 자녀 위치·사는 곳은 빼고 이름·관계만 */
    private static List<Guardian> opsFamily(List<Guardian> f) {
        return f == null ? List.of() : f.stream().map(g -> new Guardian(g.id(), g.name(), g.relation(), null, null, null)).toList();
    }

    /** 관제: 역할 거절 사유(가족 사정) 메모는 뺀다 */
    private static List<RoleCard> opsRoles(List<RoleCard> roles) {
        return roles == null ? List.of() : roles.stream().map(r -> new RoleCard(r.roleId(), r.title(), r.detail(), r.due(), r.suggested(), r.suggestedName(),
                r.assignee(), r.assigneeName(), r.state(), r.declined(), null)).toList();
    }

    /** 관제: 다시 짠 기록 중 건강·위치·돈 이야기는 가린다 */
    private static Orchestrator.View opsOrchestrator(Orchestrator.View o) {
        if (o == null) return null;
        return new Orchestrator.View(o.label(), o.headline(), o.trigger(), o.playbook(), o.steps(), o.handoffs(),
                o.events().stream().map(e -> privateText(e, null) || familyPrivate(e) ? FAMILY_ONLY : e).toList());
    }

    /** 관제에는 어머님 위치(위치 공유는 가족만)를 보내지 않는다 */
    private static First opsFirst(First f) {
        if (f == null) return null;
        return new First(f.title(), f.items().stream().filter(i -> i.source() == null || !i.source().label().startsWith("위치 공유")).toList(), f.chosen());
    }

    /** 실종: 가족이 경찰에게 들은 진행 상황을 남기면 가족 모두에게 같은 내용이 간다 (계획서 사례 ④ "경찰 공조 상황 브리핑") */
    public IncidentView policeUpdate(long incidentId, long guardianId, String text) {
        Incident inc = inc(incidentId);
        Guardian g = member(inc, guardianId);
        if (inc.type() != IncidentType.MISSING) throw new CareException("경찰 진행 상황은 실종 사고에만 남겨요");
        String t = text == null ? "" : text.strip();
        if (t.isEmpty()) throw new CareException("들은 내용을 적어 주세요");
        if (t.length() > 200) t = t.substring(0, 200);
        inc.say(g.name(), "경찰 진행: " + t);
        inc.say(AgentKind.MEDIATOR.name(), "경찰 진행 상황을 가족 모두에게 같은 내용으로 알렸어요");
        if (notifier != null) {
            List<Long> others = inc.family.stream().map(Guardian::id).filter(id -> id != guardianId).toList();
            notifier.direct(others, inc.senior.name() + " · 실종 수색 소식", g.name() + ": " + (t.length() > 60 ? t.substring(0, 60) + "…" : t),
                    "missing-" + inc.id, Map.of("kind", "INCIDENT", "incidentId", String.valueOf(inc.id)));
        }
        changed(inc);
        return view(inc);
    }

    /** 생각 흐름은 처음부터 증상·금액 없이 쓰지만, 혹시 섞이면 관제에는 가린다 */
    private static List<TraceItem> opsTrace(List<TraceItem> t) {
        return t.stream().map(x -> privateText(x.text(), null) || familyPrivate(x.text()) ? new TraceItem(x.at(), x.who(), x.kind(), FAMILY_ONLY) : x).toList();
    }

    /** 가족끼리 나누는 투표·분담·간병 기록과 몸 상태 이야기는 관제에 보내지 않는다 */
    static boolean familyPrivate(String text) {
        return text.startsWith("경찰 진행") || text.startsWith("수색 현황") || text.startsWith("마음 체크 · 최근") || text.startsWith("맞춤돌봄 · ") || text.startsWith("복지관 · ") || text.contains("찾아봤어요") || text.contains("투표") || text.contains("분담") || text.contains("간병") && text.contains("기록")
                || text.contains("어눌") || text.contains("가슴이") || text.contains("목소리");
    }

    private static boolean privateText(String text, Source source) {
        String label = source == null ? "" : source.label();
        return label.contains("보험") || label.contains("약관") || label.contains("건강 정보") || label.contains("DUR")
                || label.startsWith("위치 공유") || label.contains("두뇌") || label.contains("회복 기록") || label.contains("집 점검표")
                || text.contains("만원") || text.contains("담보") || text.contains("혈압약") || text.contains("복용") || text.contains("알레르기") || text.contains("실손")
                || text.contains("km (평소") || text.contains("평소 범위") || text.contains("두뇌 체조") || text.contains("아파요") || text.contains("위험 점수");
    }

    private static List<AgentLane> opsLanes(List<AgentLane> lanes) {
        return lanes.stream().map(l -> {
            if (l.agent() == AgentKind.COST) return new AgentLane(l.agent(), l.label(), l.state(), l.state() == RunState.DONE ? "비용·보험 계산 끝 · 금액은 가족에게만 보여요" : l.headline(), List.of());
            String headline = l.headline() != null && privateText(l.headline(), null) ? "가족에게만 보이는 내용이에요" : l.headline();
            return new AgentLane(l.agent(), l.label(), l.state(), headline, l.findings().stream().filter(f -> !privateText(f.text(), f.source())).toList());
        }).toList();
    }

    private static TimelineItem opsLine(TimelineItem t) {
        if (familyPrivate(t.text())) return new TimelineItem(t.at(), t.who(), FAMILY_ONLY);
        int reason = t.text().indexOf("못 해요 (");
        if (reason >= 0) return new TimelineItem(t.at(), t.who(), t.text().substring(0, reason + 4));
        if (t.who().equals(CALL_WATCH) && t.text().startsWith("통화에서")) return new TimelineItem(t.at(), t.who(), "AI 안부전화에서 " + (t.text().contains("119") ? "응급 " : "") + "위험 신호 · 가족에게 알렸어요");
        if (t.who().equals(CALL_WATCH) && t.text().startsWith("대화에서")) return new TimelineItem(t.at(), t.who(), "말벗 대화에서 " + (t.text().contains("119") ? "응급 " : "") + "위험 신호 · 가족에게 알렸어요");
        return t.who().equals(AgentKind.COST.name()) || privateText(t.text(), null) ? new TimelineItem(t.at(), t.who(), FAMILY_ONLY) : t;
    }

    public List<IncidentView> all() { return incidents.values().stream().sorted(Comparator.comparingLong((Incident i) -> i.id).reversed()).map(this::view).toList(); }

    private IncidentView view(Incident inc) {
        CompletableFuture<Void> f = running.get(inc.id);
        return IncidentViews.guardian(inc, f != null && !f.isDone());
    }

    private Incident inc(long id) {
        Incident i = incidents.get(id);
        if (i == null) throw new CareException("없는 사고: " + id);
        return i;
    }

    private Guardian member(Incident inc, long guardianId) {
        return inc.guardian(guardianId).orElseThrow(() -> new CareException("이 가구의 자녀가 아님: " + guardianId));
    }

    // ---------- 첫 칸 · 종류 ----------

    /** 종류 바꾸기: 새 플레이북으로 처음부터 다시 돈다 */
    public IncidentView changeType(long incidentId, long guardianId, IncidentType type) { return changeType(incidentId, guardianId, type, null, null); }

    /** note·hospital 을 같이 보내면 그 값으로 바꾼다 (부모님 SOS 로 열린 사고에 자녀가 내용을 채울 때) */
    public synchronized IncidentView changeType(long incidentId, long guardianId, IncidentType type, String note, String hospital) {
        Incident old = inc(incidentId);
        member(old, guardianId);
        if (old.type() == type) return view(old);
        // 예전 종류의 에이전트가 끝나길 기다리지 않는다: 남은 단계는 멈추고 새 플레이북으로 바로 시작
        old.cancelled = true;
        running.put(old.id, CompletableFuture.completedFuture(null));
        Incident inc = new Incident(old.id, type, old.senior, old.family, old.openedById, blankToNull(note) != null ? note : old.note,
                blankToNull(hospital) != null ? hospital : old.hospital(), old.consent, old.health, old.policies);
        incidents.put(inc.id, inc);
        Orchestrator.carry(old, inc);
        if (old.memo("warning") != null) inc.memo("warning", old.memo("warning"));
        Orchestrator.event(inc, "가족이 종류를 " + old.type().label + " → " + Ko.ro(type.label) + " 바꿈 · 앞 단계를 멈추고 새 순서로");
        inc.say(inc.nameOf(guardianId), "사고 종류를 " + Ko.ro(type.label) + " 바꿨어요");
        start(inc, Playbook.OPEN);
        return view(inc);
    }

    /** 첫 칸에서 병원(또는 지구대)을 고른다 */
    public IncidentView chooseFirst(long incidentId, long guardianId, String name) {
        Incident inc = inc(incidentId);
        Guardian g = member(inc, guardianId);
        First f = inc.first();
        if (f == null || f.items().stream().noneMatch(i -> i.name().equals(name))) throw new CareException("첫 칸에 없는 곳: " + name);
        inc.first(new First(f.title(), f.items(), name));
        if (inc.type().admitted) inc.hospital(name);
        if (inc.type() == IncidentType.COGNITIVE && ToolBox.cognitiveCenter(inc) != null) {
            inc.memo("bookedBy", g.id());
            inc.say(g.name(), name + "에 검진 예약 전화를 할게요");
            tools.all().get("makeDeadlines").run(inc);
        } else if (inc.type() == IncidentType.COGNITIVE) inc.say(g.name(), name + "에 바로 전화할게요");
        else inc.say(g.name(), Ko.ro(name) + " 정했어요");
        // 입원하는 사고: 정한 병원에 간호·간병통합 병동이 있는지 (계획서 표 8 ③ 행정)
        if (inc.type().admitted) inc.say(AgentKind.ADMIN.name(), tools.nursingLine(inc, name));
        // 병원(검진처)이 정해지면 형제 모두에게 같은 브리핑 (계획서 표 8 ② 중재)
        var brief = tools.all().get("briefFamily").run(inc);
        if (brief.headline() != null) inc.say(AgentKind.MEDIATOR.name(), brief.headline());
        changed(inc);
        return view(inc);
    }

    /** 가족 피드에 한 줄 남기기 */
    public IncidentView say(long incidentId, long guardianId, String text) {
        Incident inc = inc(incidentId);
        Guardian g = member(inc, guardianId);
        if (text == null || text.isBlank()) throw new CareException("내용이 비어 있어요");
        inc.say(g.name(), text.strip().length() > 200 ? text.strip().substring(0, 200) : text.strip());
        changed(inc);
        return view(inc);
    }

    // ---------- 역할 카드 ----------

    public IncidentView acceptRole(long incidentId, long roleId, long guardianId) {
        Incident inc = inc(incidentId);
        Guardian g = member(inc, guardianId);
        synchronized (inc) {
            RoleCard r = role(inc, roleId);
            if (r.assignee() != null && r.assignee() != guardianId) throw new CareException(r.assigneeName() + " 님이 맡았습니다");
            if ("DONE".equals(r.state())) throw new CareException("이미 끝난 일이에요");
            inc.role(new RoleCard(r.roleId(), r.title(), r.detail(), r.due(), r.suggested(), r.suggestedName(), g.id(), g.name(), "ACCEPTED", r.declined(), null));
            syncDeadlineOwners(inc);
            inc.say(g.name(), "'" + r.title() + "' 제가 할게요");
        }
        changed(inc);
        return view(inc);
    }

    /** 못 해요 → 중재가 다른 사람에게 다시 제안. 모두 못 하면 유료 서비스 제안 */
    public IncidentView declineRole(long incidentId, long roleId, long guardianId, String reason) {
        Incident inc = inc(incidentId);
        Guardian g = member(inc, guardianId);
        synchronized (inc) {
            RoleCard r = role(inc, roleId);
            if ("DONE".equals(r.state())) throw new CareException("이미 끝난 일이에요");
            if (r.assignee() != null && r.assignee() != guardianId) throw new CareException(r.assigneeName() + " 님이 맡았습니다");
            List<Long> declined = new ArrayList<>(r.declined());
            if (!declined.contains(guardianId)) declined.add(guardianId);
            List<RoleCard> roles = inc.roles();
            Guardian next = inc.family.stream().filter(x -> !declined.contains(x.id()))
                    .min(Comparator.comparingLong((Guardian x) -> roles.stream().filter(o -> o.roleId() != roleId && Objects.equals(o.assignee(), x.id())).count())
                            .thenComparing(Comparator.comparingDouble((Guardian x) -> ToolBox.kmFromSenior(inc, x)).reversed())
                            .thenComparingLong(Guardian::id))
                    .orElse(null);
            String note;
            RoleCard swapped = null;
            if (next == null) note = "모두 어렵다면 유료 동행·대행 서비스를 알아볼게요";
            else {
                // 맞바꾸기: 새로 맡을 사람에게 제안돼 있던 다른 일은 못 한다고 한 사람에게 제안한다
                RoleCard other = roles.stream().filter(o -> o.roleId() != roleId && o.assignee() == null && Objects.equals(o.suggested(), next.id())
                        && !o.declined().contains(guardianId)).findFirst().orElse(null);
                String swap = other == null ? null : other.title();
                swapped = other;
                if (other != null) inc.role(new RoleCard(other.roleId(), other.title(), other.detail(), other.due(), g.id(), g.name(),
                        null, null, "OPEN", other.declined(), null));
                note = next.name().substring(1) + "님이 맡고, " + g.name().substring(1) + "님은 " + (swap == null ? "다른 일" : "'" + swap + "'") + "을 도울까요?";
            }
            inc.role(new RoleCard(r.roleId(), r.title(), r.detail(), r.due(), next == null ? null : next.id(), next == null ? null : next.name(),
                    null, null, "OPEN", List.copyOf(declined), note));
            syncDeadlineOwners(inc);
            inc.say(g.name(), "'" + r.title() + "' 못 해요" + (reason == null || reason.isBlank() ? "" : " (" + reason + ")"));
            inc.say(AgentKind.MEDIATOR.name(), "다시 제안: " + note);
            Orchestrator.event(inc, "역할 거절 → 중재 에이전트가 형제 사정을 보고 다시 나눔");
            if (next != null && mediatorAI.enabled()) askMediator(inc, roleId, g, List.copyOf(declined), reason, swapped);
        }
        changed(inc);
        return view(inc);
    }

    /**
     * 규칙으로 먼저 다시 제안해 두고(바로 보이게), Gemini 가 사정을 읽고 판단하면 그 판단으로 바꾼다.
     * 그사이 누가 수락하거나 또 거절했으면 AI 판단은 버린다.
     */
    private void askMediator(Incident inc, long roleId, Guardian decliner, List<Long> declined, String reason, RoleCard ruleSwapped) {
        AgentLane before = inc.lane(AgentKind.MEDIATOR);
        inc.lane(new AgentLane(AgentKind.MEDIATOR, AgentKind.MEDIATOR.label, RunState.RUNNING, "형제 사정을 보고 다시 나누는 중이에요", before.findings()));
        Thread.ofVirtual().start(() -> {
            RoleCard role = role(inc, roleId);
            var proposal = mediatorAI.reassign(inc, role, decliner.id(), declined, reason);
            synchronized (inc) {
                RoleCard now = role(inc, roleId);
                boolean same = "OPEN".equals(now.state()) && now.assignee() == null && now.declined().equals(declined);
                if (proposal.isPresent() && same) {
                    var p = proposal.get();
                    Guardian to = member(inc, p.assignTo());
                    // 규칙이 해 둔 맞바꾸기를 되돌리고 AI 판단으로
                    if (ruleSwapped != null) {
                        RoleCard s = role(inc, ruleSwapped.roleId());
                        if ("OPEN".equals(s.state()) && s.assignee() == null) inc.role(ruleSwapped);
                    }
                    if (p.giveDecliner() != null) {
                        RoleCard o = role(inc, p.giveDecliner());
                        inc.role(new RoleCard(o.roleId(), o.title(), o.detail(), o.due(), decliner.id(), decliner.name(), null, null, "OPEN", o.declined(), null));
                    }
                    inc.role(new RoleCard(now.roleId(), now.title(), now.detail(), now.due(), to.id(), to.name(), null, null, "OPEN", now.declined(), p.reason()));
                    syncDeadlineOwners(inc);
                    inc.say(AgentKind.MEDIATOR.name(), "AI 판단: " + p.reason());
                    List<Finding> f = new ArrayList<>(before.findings());
                    f.add(new Finding("AI 판단 · " + p.reason(), Source.of("중재 에이전트 (Gemini 판단 · 코드 검사)")));
                    inc.lane(new AgentLane(AgentKind.MEDIATOR, AgentKind.MEDIATOR.label, RunState.DONE, "사정을 보고 다시 나눴어요", List.copyOf(f)));
                } else {
                    inc.lane(before);
                }
            }
            changed(inc);
        });
    }

    /** 비입원 경로(실종·인지·고립): 가족이 역할을 다 마치면 '가족 대응 중'에서 '돌봄·회복'으로 넘긴다.
     *  실종은 찾은 뒤에만 (찾는 중엔 그대로). 입원형은 입원·퇴원 흐름이 단계를 정한다 */
    private void afterAllRolesDone(Incident inc) {
        if (inc.admitted() || inc.stage() != Stage.DECIDING) return;
        if (inc.type() != IncidentType.MISSING && inc.type() != IncidentType.COGNITIVE && inc.type() != IncidentType.ISOLATION) return;
        if (inc.type() == IncidentType.MISSING && inc.memo("foundBy") == null) return;
        if (inc.roles().isEmpty() || !inc.roles().stream().allMatch(x -> "DONE".equals(x.state()))) return;
        inc.stage(Stage.CARE);
        inc.trace("중재 에이전트", "DONE", "가족이 역할을 다 마쳤어요 → 돌봄·회복 단계로");
    }

    public IncidentView doneRole(long incidentId, long roleId, long guardianId) {
        Incident inc = inc(incidentId);
        Guardian g = member(inc, guardianId);
        synchronized (inc) {
            RoleCard r = role(inc, roleId);
            if (r.assignee() != null && r.assignee() != guardianId) throw new CareException(r.assigneeName() + " 님이 맡았습니다");
            inc.role(new RoleCard(r.roleId(), r.title(), r.detail(), r.due(), r.suggested(), r.suggestedName(), g.id(), g.name(), "DONE", r.declined(), null));
            List<Deadline> ds = new ArrayList<>();
            for (Deadline d : inc.deadlines())
                ds.add(d.title().contains(r.title().replace("병원 가서 ", "")) ? new Deadline(d.title(), d.due(), d.dueLabel(), g.id(), g.name(), true, d.source()) : d);
            inc.deadlines(ds);
            inc.say(g.name(), "'" + r.title() + "' 했어요");
            afterAllRolesDone(inc);
        }
        changed(inc);
        return view(inc);
    }

    private static RoleCard role(Incident inc, long roleId) {
        return inc.roles().stream().filter(r -> r.roleId() == roleId).findFirst().orElseThrow(() -> new CareException("없는 역할 카드: " + roleId));
    }

    /** 역할을 맡은 사람이 바뀌면 마감 담당도 따라간다 */
    private void syncDeadlineOwners(Incident inc) {
        if (!inc.deadlines().isEmpty()) tools.all().get("makeDeadlines").run(inc);
    }

    // ---------- 결정 카드 · 퇴원 ----------

    public IncidentView vote(long incidentId, long decisionId, long guardianId, String option) {
        Incident inc = inc(incidentId);
        Guardian g = member(inc, guardianId);
        synchronized (inc) {
            DecisionCard d = inc.decisions().stream().filter(x -> x.decisionId() == decisionId).findFirst()
                    .orElseThrow(() -> new CareException("없는 결정 카드: " + decisionId));
            if ("DECIDED".equals(d.state())) throw new CareException("이미 정해졌어요: " + d.decided() + "안");
            Option picked = d.options().stream().filter(o -> o.key().equals(option)).findFirst().orElseThrow(() -> new CareException("없는 선택지: " + option));
            // 같은 안을 또 누르면(버튼 연타) 기록·알림을 다시 남기지 않는다
            if (option.equals(d.votes().get(guardianId))) return view(inc);
            Map<Long, String> votes = new LinkedHashMap<>(d.votes());
            votes.put(guardianId, option);
            boolean all = oneVote || votes.values().stream().allMatch(option::equals);
            inc.decision(new DecisionCard(d.decisionId(), d.question(), d.why(), d.options(), votes, all ? "DECIDED" : "OPEN", all ? option : null));
            inc.say(g.name(), option + "안에 투표 (" + picked.title() + ")");
            if (all) {
                inc.say(AgentKind.MEDIATOR.name(), (oneVote ? g.name() + "님 투표로 " : "모두 ") + option + "안 · " + Ko.ro(picked.title()) + " 정해졌어요");
                inc.memo("decidedLocation", picked.title());
                inc.stage(Stage.DISCHARGE);
                // 장소가 정해지면 치료·회복 에이전트가 그에 맞춰 재활 일정을 다시 짠다
                inc.trace("중재 에이전트", "HANDOFF", "가족 투표로 " + option + "안 결정 → 치료·회복 에이전트에 넘김");
                Tool rehab = tools.all().get("rehabPlan");
                if (rehab != null && inc.memo("rehab") != null) {
                    Tool.Result r = rehab.run(inc);
                    if (r.headline() != null) inc.say(AgentKind.CARE.name(), r.headline());
                }
                // 회복 장소가 정해지면 비용이 확정되므로 중재 에이전트가 분담안을 먼저 낸다 (계획서 표 8 ③ 비용 정산 리포트로 분담금 확정)
                inc.memo("recoveryBurden", picked.burden());
                inc.memo("recoveryTitle", picked.title());
                if (inc.facts() != null && inc.split() == null) {
                    Split sp = splitOf(inc, "CARE_WEIGHTED");
                    inc.split(sp);
                    inc.trace("중재 에이전트", "HANDOFF", "회복 장소 결정 → 비용 에이전트 실부담 + " + option + "안 회복비로 분담안 작성");
                    inc.say(AgentKind.MEDIATOR.name(), "분담안 · " + sp.plan().stream().map(x -> x.name() + " " + com.meonjeobom.incident.calc.CostCalculator.man(x.amount()))
                            .collect(java.util.stream.Collectors.joining(" · ")) + " (간병 반영) · 모두 동의하면 확정돼요");
                }
                // 정해진 뒤 형제 브리핑을 다시 (투표는 빠지고 분담안 동의 현황이 들어감) · 중재 칸 제목도 새 브리핑으로
                var brief = tools.all().get("briefFamily").run(inc);
                if (brief.headline() != null) {
                    inc.say(AgentKind.MEDIATOR.name(), brief.headline());
                    AgentLane ml = inc.lane(AgentKind.MEDIATOR);
                    if (ml != null) inc.lane(new AgentLane(ml.agent(), ml.label(), ml.state(), brief.headline(), ml.findings()));
                }
            }
        }
        changed(inc);
        return view(inc);
    }

    /** 퇴원 통보 → 에이전트가 다시 계획 */
    public IncidentView discharge(long incidentId, long guardianId, LocalDate date) {
        Incident inc = inc(incidentId);
        Guardian g = member(inc, guardianId);
        Playbook pb = Playbook.load(inc.type());
        if (!pb.replanOn().contains("DISCHARGE")) throw new CareException("이 사고는 퇴원 단계가 없어요");
        if (date == null) throw new CareException("퇴원 예정일이 필요해요");
        inc.dischargeDate(date);
        inc.stage(Stage.DISCHARGE);
        inc.say(g.name(), "퇴원 통보 · " + date.getMonthValue() + "월 " + date.getDayOfMonth() + "일 퇴원 예정");
        start(inc, "DISCHARGE");
        changed(inc);
        return view(inc);
    }

    // ---------- 인지장애: 검진 예약 ----------

    /** 예약했어요: 날짜를 남기면 검진 마감과 동행 역할 담당이 잡힌다 */
    public IncidentView booked(long incidentId, long guardianId, LocalDate date) {
        Incident inc = inc(incidentId);
        Guardian g = member(inc, guardianId);
        if (inc.type() != IncidentType.COGNITIVE) throw new CareException("검진 예약은 인지장애 사고에만 있어요");
        if (ToolBox.cognitiveCenter(inc) == null) throw new CareException("먼저 치매안심센터를 골라 주세요");
        if (date == null || date.isBefore(LocalDate.now())) throw new CareException("오늘 이후 날짜를 골라 주세요");
        synchronized (inc) {
            inc.memo("bookedDate", date);
            inc.memo("bookedBy", g.id());
            tools.all().get("makeDeadlines").run(inc);
            inc.say(g.name(), inc.first().chosen() + " 선별검사 " + date.getMonthValue() + "월 " + date.getDayOfMonth() + "일로 예약했어요");
        }
        changed(inc);
        return view(inc);
    }

    // ---------- 심리고립: 연락 사다리 ----------

    private static final String[] LADDER_SAY = {"",
            "",
            "자녀 모두 연락이 닿지 않아 2단계로 올렸어요 · 가까운 주민센터에 확인을 요청할게요 (시연: 실제 요청은 안 나가요)",
            "주민센터도 확인하지 못해 3단계로 올렸어요 · 119 신고를 권해요"};

    /** 연락이 닿은 이유 → 예방 에이전트가 다음에 같은 일로 놀라지 않게 할 일 (계획서 사례 ⑤: 알고 보니 휴대폰 고장) */
    public enum ReachCause {
        PHONE("휴대폰 문제 (고장·배터리·무음)", "휴대폰이 꺼지면 앱·위치 신호도 같이 끊겨요 → 이웃·통장을 보조 연락처로 두고, 노인맞춤돌봄 생활지원사 방문 확인을 신청해 두세요"),
        OUTING("외출 중", "외출하실 땐 부모님 앱 '오늘 외출해요'를 누르시면 안부전화를 못 받으셔도 사고로 넘어가지 않아요"),
        SLEEP("주무심", "안부전화 시간을 깨어 계신 때로 옮겨 보세요 (가족 앱 안부전화 시간)"),
        OTHER("기타", "같은 일이 또 있으면 가족 피드에 이유를 남겨 주세요 · 예방 에이전트가 다음 안부전화 때 참고해요");
        public final String label, next;
        ReachCause(String label, String next) { this.label = label; this.next = next; }
    }

    /** 연락이 닿았어요: 사다리를 멈추고 예방 단계로 */
    public IncidentView reached(long incidentId, long guardianId) { return reached(incidentId, guardianId, null); }

    public IncidentView reached(long incidentId, long guardianId, ReachCause cause) {
        Incident inc = inc(incidentId);
        Guardian g = member(inc, guardianId);
        if (inc.type() != IncidentType.ISOLATION) throw new CareException("연락 사다리는 심리고립 사고에만 있어요");
        synchronized (inc) {
            if (inc.memo("ladderDone") != null) throw new CareException("이미 연락이 닿았어요");
            int step = ladderStep(inc);
            inc.memo("ladderDone", g.name());
            inc.first(new First(inc.first().title(), tools.ladder(inc, step, g.name()), "연락됨"));
            inc.say(g.name(), "어머님과 연락이 닿았어요" + (cause == null ? "" : " · 이유: " + cause.label));
            inc.say(AgentKind.MEDIATOR.name(), "연락 사다리를 멈췄어요 · " + step + "단계에서 확인 · 가족 모두에게 같은 내용이 갔어요");
            if (cause != null) {
                inc.memo("reachCause", cause.name());
                AgentLane p = inc.lane(AgentKind.PREVENT);
                List<Finding> f = new ArrayList<>(p.findings());
                f.add(0, new Finding("연락이 닿은 이유 · " + cause.label + " → " + cause.next, Source.now("가족이 남긴 이유")));
                inc.lane(new AgentLane(AgentKind.PREVENT, AgentKind.PREVENT.label, RunState.DONE, "이번엔 " + cause.label + "였어요 · " + cause.next, List.copyOf(f)));
                inc.say(AgentKind.PREVENT.name(), "이번엔 " + cause.label + "였어요 · " + cause.next);
                inc.trace("예방 에이전트", "DONE", "가족이 남긴 이유(" + cause.label + ")로 다음 예방을 정함");
            }
        }
        changed(inc);
        return view(inc);
    }

    /** 다음 단계로 (시간이 지나면 저절로, 시연에서는 관제 버튼으로) */
    public IncidentView nextLadderStep(long incidentId) {
        Incident inc = inc(incidentId);
        if (inc.type() != IncidentType.ISOLATION) throw new CareException("연락 사다리는 심리고립 사고에만 있어요");
        synchronized (inc) {
            if (inc.memo("ladderDone") != null) throw new CareException("이미 연락이 닿았어요");
            int step = ladderStep(inc);
            if (step >= 3) throw new CareException("이미 마지막 단계(119)예요");
            step++;
            inc.memo("ladderStep", step);
            inc.memo("ladderAt", java.time.Instant.now());
            inc.first(new First(inc.first().title(), tools.ladder(inc, step, null), null));
            inc.say(AgentKind.MEDIATOR.name(), LADDER_SAY[step]);
        }
        changed(inc);
        return view(inc);
    }

    private static int ladderStep(Incident inc) { Object v = inc.memo("ladderStep"); return v instanceof Integer i ? i : 1; }

    /** 1분마다: 기다리는 시간이 지난 사다리는 한 단계 올린다 */
    @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    void climbLadders() {
        for (Incident inc : incidents.values()) {
            if (inc.type() != IncidentType.ISOLATION || inc.stage() == Stage.CLOSED || inc.memo("ladderDone") != null) continue;
            Object at = inc.memo("ladderAt");
            if (!(at instanceof java.time.Instant t) || ladderStep(inc) >= 3) continue;
            if (java.time.Duration.between(t, java.time.Instant.now()).toMinutes() >= tools.ladderMinutes()) {
                try { nextLadderStep(inc.id); } catch (CareException ignored) { }
            }
        }
    }

    /** 실종: 찾았어요 → 예방 에이전트 */
    public IncidentView found(long incidentId, long guardianId, boolean hurt) {
        Incident inc = inc(incidentId);
        Guardian g = member(inc, guardianId);
        Playbook pb = Playbook.load(inc.type());
        if (!pb.replanOn().contains("FOUND")) throw new CareException("실종 사고에서만 쓸 수 있어요");
        if (inc.memo("foundBy") != null) throw new CareException("이미 찾았다고 남겼어요");
        inc.memo("foundBy", g.name());
        inc.say(g.name(), hurt ? "찾았어요 · 다치셔서 병원으로 가요" : "찾았어요 · 무사하세요");
        if (hurt) inc.admitted(true);
        start(inc, "FOUND");
        // 다치셨으면 중재 에이전트가 치료·비용·행정을 사람 없이 다시 부른다 (예전엔 가족이 종류를 바꿔야 했음)
        if (hurt) agentEvent(inc.id, AgentKind.MEDIATOR, "HURT", "찾았는데 다치셨어요");
        return view(inc);
    }

    public IncidentView close(long incidentId, long guardianId) {
        Incident inc = inc(incidentId);
        Guardian g = member(inc, guardianId);
        inc.stage(Stage.CLOSED);
        inc.say(g.name(), "사고 대응을 마쳤어요");
        changed(inc);
        return view(inc);
    }

    // ---------- 돈 (자녀 앱만) ----------

    /** 분담안은 누가 요청해야 만든다. method: CARE_WEIGHTED(간병 반영, 기본) · EQUAL(균등) */
    public IncidentView requestSplit(long incidentId, long guardianId, String method) {
        Incident inc = inc(incidentId);
        Guardian g = member(inc, guardianId);
        synchronized (inc) {
            Facts f = inc.facts();
            if (f == null) throw new CareException("아직 비용 계산이 끝나지 않았어요");
            String m = method == null || method.isBlank() ? "CARE_WEIGHTED" : method;
            if (!m.equals("CARE_WEIGHTED") && !m.equals("EQUAL")) throw new CareException("지원하지 않는 방식: " + m + " (소득 비례는 소득 정보가 없어 준비 중)");
            inc.split(splitOf(inc, m));
            inc.say(g.name(), "분담안을 요청했어요 (" + (m.equals("EQUAL") ? "균등" : "간병 반영") + ")");
        }
        changed(inc);
        return view(inc);
    }

    public IncidentView contribute(long incidentId, long guardianId, String kind, Integer days, Long amount) {
        Incident inc = inc(incidentId);
        Guardian g = member(inc, guardianId);
        if (kind == null || !List.of("CARE_DAY", "PAID", "VISIT").contains(kind)) throw new CareException("kind 는 CARE_DAY · PAID · VISIT");
        synchronized (inc) {
            inc.addContribution(new Contribution(g.id(), g.name(), kind, days, amount, SplitCalculator.worth(kind, days, amount)));
            Split s = inc.split();
            if (s != null && inc.facts() != null) inc.split(splitOf(inc, s.method()));
            inc.say(g.name(), switch (kind) { case "CARE_DAY" -> "간병 " + days + "일을 기록했어요"; case "PAID" -> "먼저 낸 돈을 기록했어요"; default -> "병원 동행을 기록했어요"; });
        }
        changed(inc);
        return view(inc);
    }

    /**
     * 분담 기준 = 입원 실부담(비용 에이전트 계산) + 가족이 정한 회복 장소의 실부담(결정 카드의 안).
     * 회복 장소를 아직 안 정했으면 입원 실부담만. 금액은 코드가 계산한다.
     */
    private Split splitOf(Incident inc, String method) {
        long net = inc.facts().net();
        long rec = inc.memo("recoveryBurden") instanceof Number n ? n.longValue() : 0L;   // 저장·복원 뒤엔 Integer 일 수 있음
        Split s = SplitCalculator.split(method, net + rec, inc.family, inc.contributions());
        String base = rec == 0 ? "입원 실부담 " + com.meonjeobom.incident.calc.CostCalculator.man(net) + " 기준 · "
                : "입원 실부담 " + com.meonjeobom.incident.calc.CostCalculator.man(net) + " + 회복(" + inc.memo("recoveryTitle") + ") "
                  + com.meonjeobom.incident.calc.CostCalculator.man(rec) + " = " + com.meonjeobom.incident.calc.CostCalculator.man(net + rec) + " 기준 · ";
        return new Split(s.method(), s.plan(), s.agreed(), s.state(), base + s.explain());
    }

    public IncidentView agreeSplit(long incidentId, long guardianId) {
        Incident inc = inc(incidentId);
        Guardian g = member(inc, guardianId);
        synchronized (inc) {
            Split s = inc.split();
            if (s == null) throw new CareException("분담안이 아직 없어요 · 먼저 요청해 주세요");
            List<Long> agreed = new ArrayList<>(s.agreed());
            if (!agreed.contains(guardianId)) agreed.add(guardianId);
            boolean all = inc.family.stream().allMatch(x -> agreed.contains(x.id()));
            inc.split(new Split(s.method(), s.plan(), List.copyOf(agreed), all ? "AGREED" : "PROPOSED", s.explain()));
            inc.say(g.name(), "분담안에 동의했어요" + (all ? " · 확정" : ""));
        }
        changed(inc);
        return view(inc);
    }

    /** 시연 초기화 */
    @org.springframework.beans.factory.annotation.Autowired(required = false) private LifeSignals signals;

    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.recovery.BrainTraining brain;
    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.recovery.HomeCheck homeCheck;

    /** 시연 처음 상태로: 사고뿐 아니라 사고가 읽는 시연 기록(생존 신호·위치 평소 범위·두뇌 체조·집 점검)도 되돌린다 (리허설을 반복해도 같은 장면) */
    public void reset() {
        if (signals != null) signals.reset();
        if (location != null) location.seedDemo();
        if (brain != null) brain.reset();
        if (homeCheck != null) homeCheck.reset();
        incidents.clear();
        running.clear();
        profiles.resetDemo();
        if (notifier != null) notifier.reset();
        sse.broadcast("change", Map.of("incidentReset", true));
        if (store != null) store.mark("incidents", this::snapshot);
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s; }
}
