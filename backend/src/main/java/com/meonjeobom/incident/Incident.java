package com.meonjeobom.incident;

import com.meonjeobom.incident.Model.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 사고 건 하나이자 에이전트들이 같이 쓰는 공유 상태(CaseState).
 * 여러 에이전트가 동시에 쓰므로 바꿀 때는 이 객체를 잠근다 (synchronized 메서드).
 */
public class Incident {
    public final long id;
    public final SeniorInfo senior;
    public final List<Guardian> family;
    public final LocalDateTime openedAt;
    /** 안부전화 에이전트가 연 사고 (사람이 누르기 전에) */
    public static final long CALL_AGENT = -1;
    /** 위치 공유의 평소 범위 이탈로 예방 에이전트가 연 사고 */
    public static final long LOCATION_AGENT = -2;
    public final long openedById;
    public final String openedBy;
    public final String note;
    /** 사고가 열릴 때의 동의·건강·보험 (동의 안 한 항목은 비어 있다) */
    public final Consent consent;
    public final Health health;
    public final List<Policy> policies;

    private IncidentType type;
    private boolean admitted;
    private Stage stage = Stage.FIRST;
    private String hospital;
    private First first;
    private LocalDate dischargeDate;
    private Facts facts;
    private Split split;
    private final Map<AgentKind, AgentLane> lanes = new EnumMap<>(AgentKind.class);
    private final Map<String, RunState> steps = new LinkedHashMap<>();
    private final List<RoleCard> roles = new ArrayList<>();
    private final List<DecisionCard> decisions = new ArrayList<>();
    private final List<Deadline> deadlines = new ArrayList<>();
    private final List<Contribution> contributions = new ArrayList<>();
    private final List<TimelineItem> timeline = new ArrayList<>();
    /** 도구끼리 주고받는 메모 (예: recommendLocation=요양병원, conflict=...) */
    private final Map<String, Object> memo = new ConcurrentHashMap<>();
    /** 단계 실행 기록: 테스트·관제용 */
    public final List<StepLog> stepLog = new CopyOnWriteArrayList<>();
    /** 에이전트 생각 흐름 (최근 120줄, 사고와 함께 저장) */
    private final List<TraceItem> trace = new CopyOnWriteArrayList<>();
    /** 종류를 바꿔 새 사고로 갈아탔으면 true: 남은 단계는 돌지 않는다 */
    public volatile boolean cancelled;
    private final AtomicLong seq = new AtomicLong();

    public record StepLog(String stepId, AgentKind agent, RunState result, Instant start, Instant end) {}

    public Incident(long id, IncidentType type, SeniorInfo senior, List<Guardian> family, long openedById, String note,
                    String hospital, Consent consent, Health health, List<Policy> policies) {
        this(id, type, senior, family, openedById, note, hospital, consent, health, policies, LocalDateTime.now());
    }

    private Incident(long id, IncidentType type, SeniorInfo senior, List<Guardian> family, long openedById, String note,
                     String hospital, Consent consent, Health health, List<Policy> policies, LocalDateTime openedAt) {
        this.openedAt = openedAt;
        this.id = id;
        this.type = type;
        this.admitted = type.admitted;
        this.senior = senior;
        this.family = List.copyOf(family);
        this.openedById = openedById;
        this.openedBy = family.stream().filter(g -> g.id() == openedById).findFirst()
                .map(g -> g.name() + " (" + g.relation() + ")").orElse(openedById == CALL_AGENT ? "안부전화 에이전트" : openedById == LOCATION_AGENT ? "예방 에이전트 (위치)"
                        : type == IncidentType.ISOLATION ? "AI 안부전화" : "부모님 앱");
        this.note = note;
        this.hospital = hospital;
        this.consent = consent;
        this.health = consent.health() ? health : Health.empty();
        this.policies = consent.insurance() ? List.copyOf(policies) : List.of();
        for (AgentKind k : AgentKind.values()) lanes.put(k, new AgentLane(k, k.label, RunState.WAITING, null, List.of()));
    }

    public long nextId() { return seq.incrementAndGet(); }

    // ---------- 저장·복원 (서버를 다시 켜도 사고가 남게) ----------

    /** DB 에 JSON 으로 저장하는 모양 */
    public record Saved(long id, IncidentType type, boolean admitted, Stage stage, SeniorInfo senior, List<Guardian> family,
                        LocalDateTime openedAt, long openedById, String note, String hospital, Consent consent, Health health,
                        List<Policy> policies, First first, LocalDate dischargeDate, Facts facts, Split split, List<AgentLane> lanes,
                        Map<String, RunState> steps, List<RoleCard> roles, List<DecisionCard> decisions, List<Deadline> deadlines,
                        List<Contribution> contributions, List<TimelineItem> timeline, Map<String, Object> memo, long seq,
                        List<TraceItem> trace) {}

    public synchronized Saved save() {
        return new Saved(id, type, admitted, stage, senior, family, openedAt, openedById, note, hospital, consent, health, policies,
                first, dischargeDate, facts, split, List.copyOf(lanes.values()), new LinkedHashMap<>(steps), List.copyOf(roles),
                List.copyOf(decisions), List.copyOf(deadlines), List.copyOf(contributions), List.copyOf(timeline), new LinkedHashMap<>(memo), seq.get(),
                List.copyOf(trace));
    }

    /** 메모에 넣는 값 중 모양이 있는 것 (나머지는 글자) */
    private static final Map<String, com.fasterxml.jackson.core.type.TypeReference<?>> MEMO_TYPES = Map.of(
            "optionFacts", new com.fasterxml.jackson.core.type.TypeReference<LinkedHashMap<String, Facts>>() {},
            "support", new com.fasterxml.jackson.core.type.TypeReference<List<Support>>() {},
            "ladderAt", new com.fasterxml.jackson.core.type.TypeReference<java.time.Instant>() {},
            "bookedDate", new com.fasterxml.jackson.core.type.TypeReference<LocalDate>() {},
            "bookedBy", new com.fasterxml.jackson.core.type.TypeReference<Long>() {},
            "ladderStep", new com.fasterxml.jackson.core.type.TypeReference<Integer>() {},
            "coverageCount", new com.fasterxml.jackson.core.type.TypeReference<Integer>() {},
            "severeSpecial", new com.fasterxml.jackson.core.type.TypeReference<Boolean>() {},
            "warning", new com.fasterxml.jackson.core.type.TypeReference<Warning>() {},
            "rehab", new com.fasterxml.jackson.core.type.TypeReference<Rehab>() {});

    public static Incident restore(Saved s, com.fasterxml.jackson.databind.ObjectMapper json) {
        Incident i = new Incident(s.id(), s.type(), s.senior(), s.family(), s.openedById(), s.note(), s.hospital(), s.consent(),
                s.health() == null ? Health.empty() : s.health(), s.policies() == null ? List.of() : s.policies(), s.openedAt());
        i.admitted = s.admitted();
        i.stage = s.stage();
        i.first = s.first();
        i.dischargeDate = s.dischargeDate();
        i.facts = s.facts();
        i.split = s.split();
        if (s.lanes() != null) s.lanes().forEach(l -> i.lanes.put(l.agent(), l.state() == RunState.RUNNING
                ? new AgentLane(l.agent(), l.label(), RunState.DONE, l.headline(), l.findings()) : l)); // 꺼질 때 돌던 단계는 끝난 것으로
        if (s.steps() != null) i.steps.putAll(s.steps());
        if (s.roles() != null) i.roles.addAll(s.roles());
        if (s.decisions() != null) i.decisions.addAll(s.decisions());
        if (s.deadlines() != null) i.deadlines.addAll(s.deadlines());
        if (s.contributions() != null) i.contributions.addAll(s.contributions());
        if (s.trace() != null) i.trace.addAll(s.trace());
        if (s.timeline() != null) i.timeline.addAll(s.timeline());
        if (s.memo() != null) s.memo().forEach((k, v) -> {
            var t = MEMO_TYPES.get(k);
            i.memo.put(k, t == null ? v : json.convertValue(v, t));
        });
        i.seq.set(s.seq());
        return i;
    }

    public Optional<Guardian> guardian(long guardianId) { return family.stream().filter(g -> g.id() == guardianId).findFirst(); }

    public String nameOf(Long guardianId) {
        return guardianId == null ? null : guardian(guardianId).map(Guardian::name).orElse("가족");
    }

    // ---------- 읽기 ----------
    public synchronized IncidentType type() { return type; }
    public synchronized boolean admitted() { return admitted; }
    public synchronized Stage stage() { return stage; }
    public synchronized String hospital() { return hospital; }
    public synchronized First first() { return first; }
    public synchronized LocalDate dischargeDate() { return dischargeDate; }
    public synchronized Facts facts() { return facts; }
    public synchronized Split split() { return split; }
    public synchronized List<AgentLane> lanes() { return List.copyOf(lanes.values()); }
    public synchronized AgentLane lane(AgentKind k) { return lanes.get(k); }
    public synchronized Map<String, RunState> steps() { return new LinkedHashMap<>(steps); }
    public synchronized List<RoleCard> roles() { return List.copyOf(roles); }
    public synchronized List<DecisionCard> decisions() { return List.copyOf(decisions); }
    public synchronized List<Deadline> deadlines() { return List.copyOf(deadlines); }
    public synchronized List<Contribution> contributions() { return List.copyOf(contributions); }
    public synchronized List<TimelineItem> timeline() { return List.copyOf(timeline); }
    public Object memo(String key) { return memo.get(key); }
    public String memoText(String key) { Object v = memo.get(key); return v == null ? null : v.toString(); }

    // ---------- 쓰기 ----------
    public synchronized void type(IncidentType t) { this.type = t; this.admitted = t.admitted; }
    public synchronized void admitted(boolean a) { this.admitted = a; }
    public synchronized void stage(Stage s) { this.stage = s; }
    public synchronized void hospital(String h) { this.hospital = h; }
    public synchronized void first(First f) { this.first = f; }
    public synchronized void dischargeDate(LocalDate d) { this.dischargeDate = d; }
    public synchronized void facts(Facts f) { this.facts = f; }
    public synchronized void split(Split s) { this.split = s; }
    public synchronized void lane(AgentLane l) { lanes.put(l.agent(), l); }
    public synchronized void step(String stepId, RunState s) { steps.put(stepId, s); }
    public void memo(String key, Object value) { if (value == null) memo.remove(key); else memo.put(key, value); }

    public synchronized void say(String who, String text) { timeline.add(new TimelineItem(LocalDateTime.now(), who, text)); }

    /** 에이전트가 사고 종류를 바꿔 새로 짤 때: 그동안의 기록과 생각 흐름을 이어 붙인다 */
    public void carryHistory(Incident from) {
        List<TimelineItem> t = from.timeline();
        synchronized (this) { timeline.addAll(0, t); }
        for (TraceItem x : from.trace()) trace(x.at(), x.who(), x.kind(), x.text());
    }

    public void trace(String who, String kind, String text) { trace(LocalDateTime.now(), who, kind, text); }

    public void trace(LocalDateTime at, String who, String kind, String text) {
        trace.add(new TraceItem(at, who, kind, text));
        while (trace.size() > 120) trace.remove(0);
    }

    /** 시각 순 (안부전화에서 들은 말은 사고가 열리기 전 시각이라 맨 앞) */
    public List<TraceItem> trace() {
        List<TraceItem> t = new ArrayList<>(trace);
        t.sort(java.util.Comparator.comparing(TraceItem::at));
        return t;
    }

    public synchronized void roles(List<RoleCard> list) { roles.clear(); roles.addAll(list); }
    public synchronized void role(RoleCard r) { roles.replaceAll(x -> x.roleId() == r.roleId() ? r : x); }
    public synchronized void addDecision(DecisionCard d) { decisions.add(d); }
    public synchronized void decision(DecisionCard d) { decisions.replaceAll(x -> x.decisionId() == d.decisionId() ? d : x); }
    public synchronized void deadlines(List<Deadline> list) { deadlines.clear(); deadlines.addAll(list); }
    public synchronized void addContribution(Contribution c) { contributions.add(c); }
}
