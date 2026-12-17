package com.meonjeobom.incident;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 사고 대응(v2)에서 쓰는 값 모양. 앱으로 나가는 JSON과 같은 이름을 쓴다 (docs/api.md) */
public final class Model {
    private Model() {}

    public enum IncidentType {
        FRACTURE("외상골절", true), ACUTE("급성통증", true), MISSING("안전실종", false),
        COGNITIVE("인지장애", false), ISOLATION("심리고립", false);
        public final String label;
        public final boolean admitted;
        IncidentType(String label, boolean admitted) { this.label = label; this.admitted = admitted; }
    }

    public enum AgentKind {
        CARE("치료·회복"), COST("비용"), ADMIN("행정"), MEDIATOR("중재"), PREVENT("예방");
        public final String label;
        AgentKind(String label) { this.label = label; }
    }

    public enum RunState { WAITING, RUNNING, DONE, SKIPPED, FAILED }

    /** FIRST 첫 칸 · PLANNING 에이전트 실행 · DECIDING 자녀 결정 대기 · CARE 입원 중 · DISCHARGE 퇴원 준비 · CLOSED */
    public enum Stage { FIRST, PLANNING, DECIDING, CARE, DISCHARGE, CLOSED }

    /** 결과마다 붙는 출처 칩 */
    public record Source(String label, LocalDateTime at) {
        public static Source of(String label) { return new Source(label, null); }
        public static Source now(String label) { return new Source(label, LocalDateTime.now()); }
    }

    public record Finding(String text, Source source) {}

    /**
     * 에이전트 생각 흐름 한 줄 (대시보드 실시간 로그). kind: HEARD 들음 · START 시작 · PLAN 계획 · CALL 호출 · TOOL 도구·데이터 · DONE 끝 · SKIP 건너뜀 · HANDOFF 넘겨줌.
     * 증상·금액·이름은 넣지 않는다 (관제에도 그대로 간다)
     */
    public record TraceItem(LocalDateTime at, String who, String kind, String text) {}

    /** state: 연락 사다리처럼 단계가 있는 첫 칸만 (DONE 끝남 · NOW 지금 · NEXT 다음 · SKIPPED 필요 없음). 나머지는 null */
    public record FirstItem(String name, String detail, Double lat, Double lng, String tel, Source source, String state) {
        public FirstItem(String name, String detail, Double lat, Double lng, String tel, Source source) { this(name, detail, lat, lng, tel, source, null); }
    }

    /**
     * 퇴원 뒤 재활 연결 (치료·회복 에이전트). places: 복지부 지정 회복기 재활의료기관과 집 근처 재택의료·가정간호·방문간호 (공공데이터).
     * chosen: 가족이 고른 퇴원 뒤 장소 (결정 카드 제목, 고르기 전엔 null). roadmap: 그에 맞춘 재활 일정 (코드 템플릿)
     */
    public record Rehab(String chosen, List<FirstItem> places, List<String> roadmap) {}

    /** 첫 칸 카드. chosen = 자녀가 고른 항목 이름 */
    public record First(String title, List<FirstItem> items, String chosen) {}

    public record AgentLane(AgentKind agent, String label, RunState state, String headline, List<Finding> findings) {}

    /** state: OPEN · ACCEPTED · DONE */
    public record RoleCard(long roleId, String title, String detail, LocalDateTime due, Long suggested, String suggestedName,
                           Long assignee, String assigneeName, String state, List<Long> declined, String note) {}

    public record Option(String key, String title, long burden, String burdenLabel, List<String> notes, List<Source> sources) {}

    /** state: OPEN · DECIDED. votes: 자녀 id → "A"/"B"/null */
    public record DecisionCard(long decisionId, String question, String why, List<Option> options,
                               Map<Long, String> votes, String state, String decided) {}

    public record Deadline(String title, LocalDate due, String dueLabel, Long owner, String ownerName, boolean done, Source source) {}

    public record CostItem(String item, long total, long insurance, long support, long self) {}

    public record Covered(String insurer, String coverage, long amount, String note) {}

    public record Support(String id, String name, long amount, String status, String timing, Source source) {}

    /** 사실: 전부 코드가 계산한 숫자 */
    public record Facts(long estimate, List<CostItem> items, List<Covered> insurance, List<Support> support,
                        long insuranceTotal, long supportTotal, long net) {}

    /** kind: CARE_DAY(간병한 날) · PAID(먼저 낸 돈) · VISIT(병원 동행) */
    public record Contribution(long guardianId, String name, String kind, Integer days, Long amount, long worth) {}

    public record SplitShare(long guardianId, String name, long amount) {}

    /** state: PROPOSED · AGREED */
    public record Split(String method, List<SplitShare> plan, List<Long> agreed, String state, String explain) {}

    public record Money(Facts facts, List<Contribution> contributions, Split split, String note) {}

    public record TimelineItem(LocalDateTime at, String who, String text) {}

    /** 안부전화 에이전트의 위험 신호 경고. 판정은 코드 규칙(RedFlagRules), 진단이 아니라 경고. aiSigns: AI가 근거와 함께 보탠 증상 */
    public record Warning(String level, String title, List<String> signs, List<String> quotes, String action, String note,
                          String source, String via, LocalDateTime at, List<String> aiSigns) {}

    // ---------- 평소에 등록해 두는 정보 ----------

    public record Consent(boolean basic, boolean health, boolean insurance, boolean callSummary, String notice, LocalDateTime updatedAt) {
        public static final String NOTICE = "보험 정보로 자녀들이 병원비·간병비를 계산하고 나눕니다. 그 의논은 어머님 화면에는 나오지 않습니다.";
        public static Consent basicOnly() { return new Consent(true, false, false, false, NOTICE, LocalDateTime.now()); }
    }

    /** bloodType: "A형 Rh+" 등 · careGrade: 장기요양 등급 ("없음", "1등급"~"5등급", "인지지원등급", "신청 중") */
    public record Health(List<String> medicines, List<String> conditions, List<String> allergies, String hospital,
                         String bloodType, String careGrade) {
        public static Health empty() { return new Health(List.of(), List.of(), List.of(), null, null, null); }
        public static final java.util.Set<String> BLOOD = java.util.Set.of("A형 Rh+", "A형 Rh-", "B형 Rh+", "B형 Rh-", "O형 Rh+", "O형 Rh-", "AB형 Rh+", "AB형 Rh-", "모름");
        public static final java.util.Set<String> GRADES = java.util.Set.of("없음", "1등급", "2등급", "3등급", "4등급", "5등급", "인지지원등급", "신청 중", "모름");
    }

    /** unit: DAY 하루당 · ONCE 한 번 · RATE 비율. tags 는 이름에서 코드가 읽어 낸 뜻 */
    public record Coverage(String name, long amount, String unit, List<String> tags) {}

    public record Period(String from, String to) {}

    /** kind: SILSON 실손 · FIXED 정액 */
    public record Policy(long policyId, String insurer, String product, String version, String kind, Integer silsonGeneration,
                         Period period, boolean active, int coverageCount, List<Coverage> coverages, String source) {}

    /** 자녀 한 명. lat/lng 는 사는 곳 근처 (모르면 null) */
    public record Guardian(long id, String name, String relation, String lives, Double lat, Double lng) {}

    public record SeniorInfo(long id, String name, String gu, Double lat, Double lng) {}
}
