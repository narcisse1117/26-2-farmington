package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;

import java.time.LocalDateTime;
import java.util.*;

import static com.meonjeobom.incident.calc.CostCalculator.won;

/**
 * 완료 보고서 (가족만). 계획서의 "예상 의료비 영수증 및 국가 보조금 신청 완료 보고서"와 "객관적 비용 분담 리포트"를 한 장으로.
 * 다섯 에이전트가 한 일을 순서대로 모은다. 문장은 코드 템플릿, 숫자는 비용 에이전트가 계산한 그대로 (AI가 만들지 않는다).
 */
public final class IncidentReport {
    public record Section(String agent, String title, List<String> lines) {}

    public record Report(long incidentId, String title, LocalDateTime createdAt, List<Section> sections, String note) {}

    private IncidentReport() {}

    public static Report of(IncidentView v, List<AdminForms.FormView> forms) {
        List<Section> s = new ArrayList<>();
        lane(v, AgentKind.PREVENT).ifPresent(l -> s.add(new Section("PREVENT", "감지 · 예방 에이전트",
                List.of(Objects.requireNonNullElse(v.orchestrator().trigger(), l.headline())))));

        List<String> care = new ArrayList<>();
        if (v.first() != null) care.add(v.first().title() + (v.first().chosen() == null ? " · 아직 고르지 않음" : " → " + v.first().chosen()));
        if (v.medCard() != null) care.add("약 카드 · " + v.medCard());
        if (v.dischargeDate() != null) care.add("퇴원 예정 " + v.dischargeDate());
        if (v.rehab() != null) {
            if (v.rehab().chosen() != null) care.add("회복 장소 · " + v.rehab().chosen());
            care.addAll(v.rehab().roadmap().stream().limit(4).toList());
        }
        if (!care.isEmpty()) s.add(new Section("CARE", "병원·회복 · 치료·회복 에이전트", care));

        List<String> admin = new ArrayList<>();
        if (v.money() != null) for (Support x : v.money().facts().support()) admin.add(x.name() + " · " + x.status() + " · 출처 " + x.source().label());
        for (AdminForms.FormView f : forms) {
            String state = f.sentAt() != null ? "가족 승인으로 대행 전송 (" + f.sentBy() + ", 접수번호 " + f.receipt() + ")"
                    : f.submittedAt() != null ? "가족이 직접 냄 (" + f.submittedBy() + ")" : "초안 · 아직 안 냄";
            admin.add(f.title() + " · " + state);
        }
        if (!admin.isEmpty()) s.add(new Section("ADMIN", "지원 제도·신청 · 행정 에이전트", admin));

        if (v.money() != null) {
            Facts m = v.money().facts();
            List<String> cost = new ArrayList<>();
            cost.add("예상 의료비 " + won(m.estimate()));
            cost.add("보험 " + won(m.insuranceTotal()) + " · 지원 " + won(m.supportTotal()));
            cost.add("가족 실부담 " + won(m.net()));
            Split split = v.money().split();
            if (split != null && split.plan() != null)
                for (SplitShare x : split.plan()) cost.add(x.name() + " 분담 " + won(x.amount()) + ("AGREED".equals(split.state()) ? " (모두 동의)" : " (제안)"));
            s.add(new Section("COST", "비용·분담 · 비용 에이전트", cost));
        }

        List<String> med = new ArrayList<>();
        for (RoleCard r : v.roles())
            med.add(r.title() + " · " + (r.assigneeName() != null ? r.assigneeName() + " 맡음" : r.suggestedName() != null ? r.suggestedName() + " 제안" : "아직 없음"));
        for (DecisionCard d : v.decisions())
            med.add(d.question() + " · " + ("DECIDED".equals(d.state()) ? d.decided() + "안으로 결정" : "투표 중"));
        if (!med.isEmpty()) s.add(new Section("MEDIATOR", "가족 역할·결정 · 중재 에이전트", med));

        List<String> left = v.deadlines().stream().filter(d -> !d.done())
                .map(d -> d.title() + " · " + d.dueLabel() + (d.ownerName() == null ? "" : " · " + d.ownerName())).toList();
        if (!left.isEmpty()) s.add(new Section("NEXT", "남은 일", left));

        lane(v, AgentKind.PREVENT).filter(l -> l.findings().size() > 1 || v.dischargeDate() != null)
                .ifPresent(l -> s.add(new Section("PREVENT", "재발 방지 · 예방 에이전트",
                        l.findings().stream().map(Finding::text).filter(t -> !t.startsWith("감지 경로") && !t.startsWith("판정 ·")).limit(5).toList())));

        return new Report(v.incidentId(), v.seniorName() + " · " + v.typeLabel() + " 대응 보고서", LocalDateTime.now().withNano(0), List.copyOf(s),
                "숫자는 서버 코드가 계산했고 AI는 만들지 않았어요. 신청 '대행 전송'은 시연이라 실제 기관에는 나가지 않아요. 가족에게만 보여요");
    }

    private static Optional<AgentLane> lane(IncidentView v, AgentKind k) {
        return v.agents().stream().filter(a -> a.agent() == k && a.state() == RunState.DONE).findFirst();
    }
}
