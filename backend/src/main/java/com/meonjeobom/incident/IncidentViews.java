package com.meonjeobom.incident;

import com.meonjeobom.incident.Model.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static com.meonjeobom.incident.calc.CostCalculator.man;

/** 앱으로 나가는 사고 화면 모양 (docs/api.md 5·7절) */
public final class IncidentViews {
    private IncidentViews() {}

    public static final String MONEY_NOTE = "숫자는 서버 코드가 계산하고, AI는 설명만 씁니다";

    /** 자녀용: 돈·투표까지 전부 */
    public record IncidentView(long incidentId, long seniorId, String seniorName, String type, String typeLabel, boolean admitted,
                               String stage, boolean running, LocalDateTime openedAt, String openedBy, String note, String hospital,
                               LocalDate dischargeDate, First first, List<AgentLane> agents, String medCard,
                               List<RoleCard> roles, List<DecisionCard> decisions, List<Deadline> deadlines,
                               Money money, List<Guardian> family, List<TimelineItem> timeline, Orchestrator.View orchestrator,
                               Warning warning, Rehab rehab, List<TraceItem> trace) {}

    public record Who(String name, String doing) {}
    public record InsuranceLine(String text, List<String> docs) {}

    /** 부모님용: 형제 분담·투표는 넣지 않는다. 보험금은 어머님 돈이라 넣는다 */
    public record SeniorIncidentView(long incidentId, String typeLabel, String headline, String sub, List<Who> who,
                                     List<InsuranceLine> insurance, String moneyLine, boolean recovering, String alert) {}

    static Rehab rehab(Incident inc) { return inc.memo("rehab") instanceof Rehab r ? r : null; }

    /** 관제: 공공기관 목록만. 가족이 고른 장소와 일정은 가족 일이라 보내지 않는다 */
    static Rehab opsRehab(Rehab r) { return r == null ? null : new Rehab(null, r.places(), List.of()); }

    public static IncidentView guardian(Incident inc, boolean running) {
        Facts facts = inc.facts();
        Money money = facts == null ? null : new Money(facts, inc.contributions(), inc.split(), MONEY_NOTE);
        return new IncidentView(inc.id, inc.senior.id(), inc.senior.name(), inc.type().name(), inc.type().label, inc.admitted(),
                inc.stage().name(), running, inc.openedAt, inc.openedBy, inc.note, inc.hospital(), inc.dischargeDate(), inc.first(),
                inc.lanes(), inc.memoText("medCard"), inc.roles(), inc.decisions(), inc.deadlines(), money, inc.family, inc.timeline(),
                Orchestrator.view(inc, running), warning(inc), rehab(inc), inc.trace());
    }

    public static SeniorIncidentView senior(Incident inc) {
        List<Who> who = new ArrayList<>();
        for (RoleCard r : inc.roles()) if (r.assignee() != null) who.add(new Who(r.assigneeName(), "DONE".equals(r.state()) ? r.title() + " ✓" : r.title()));
        Facts f = inc.facts();
        List<InsuranceLine> ins = new ArrayList<>();
        if (f != null && f.insuranceTotal() > 0)
            ins.add(new InsuranceLine("보험에서 약 " + man(f.insuranceTotal()) + "이 나와요", List.of("진료비 영수증", "진료비 세부내역서")));
        // 실종을 찾은 뒤: 그날 일을 다시 떠올리게 하지 않는 말로 (수색 역할·'그 자리에 계세요'도 내린다)
        boolean found = inc.type() == IncidentType.MISSING && inc.memo("foundBy") != null;
        if (found) who.clear();
        String headline = switch (inc.type()) {
            case MISSING -> found ? "자녀들이 곁에서 챙기고 있어요" : "자녀들이 찾고 있어요";
            case COGNITIVE -> "자녀들이 검진을 알아보고 있어요";
            case ISOLATION -> "자녀들이 안부를 챙기고 있어요";
            default -> inc.dischargeDate() != null ? "자녀들이 퇴원 뒤를 준비하고 있어요" : "자녀들이 병원과 간병을 정리하고 있어요";
        };
        long days = java.time.temporal.ChronoUnit.DAYS.between(inc.openedAt.toLocalDate(), LocalDate.now()) + 1;
        String sub = inc.admitted() ? "입원 " + days + "일째" : days + "일째";
        Split s = inc.split();
        String moneyLine = f == null ? null : s != null && "AGREED".equals(s.state()) ? "병원비는 자녀들이 정리했어요" : "병원비는 자녀들이 챙기고 있어요";
        Warning w = warning(inc);
        String heard = w != null && CallWatchAgent.CHAT_VIA.equals(w.via()) ? "봄이와 이야기하다 걱정되는 말씀을 듣고" : "AI 안부전화에서 걱정되는 말씀을 듣고";
        String alert = w == null || found ? null : switch (inc.type()) {
            case MISSING -> "그 자리에 계세요. " + heard + " 자녀들에게 알렸어요. 곧 전화드려요";
            case COGNITIVE -> null; // 기억 이야기는 어머님께 놀랄 알림을 띄우지 않는다 (자녀가 검진을 챙김)
            case ISOLATION -> heard + " 자녀들에게 오늘 연락드리라고 전했어요"
                    + ("CRISIS".equals(w.title()) || w.title().contains("힘드신") ? ". 힘드시면 언제든 109에 전화하시면 이야기를 들어 드려요" : "");
            default -> "지금 바로 119에 전화하세요. " + heard + " 자녀들에게도 알렸어요";
        };
        return new SeniorIncidentView(inc.id, inc.type().label, headline, sub, List.copyOf(who), List.copyOf(ins), moneyLine, inc.dischargeDate() != null, alert);
    }

    static Warning warning(Incident inc) { return inc.memo("warning") instanceof Warning w ? w : null; }

    /** 관제(구청)용: 응급 신호가 있었다는 것만. 증상·말은 가족에게만 */
    public static Warning opsWarning(Warning w) {
        if (w == null) return null;
        // 관제에는 증상·말 대신 신호의 세기만 (어떤 사고인지는 사고 종류로 보인다)
        return new Warning(w.level(), "EMERGENCY".equals(w.level()) ? "AI 안부전화 응급 신호" : "AI 안부전화 위험 신호", List.of(), List.of(), w.action(), w.note(), null, w.via(), w.at(), List.of());
    }
}
