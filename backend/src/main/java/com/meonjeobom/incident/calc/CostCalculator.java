package com.meonjeobom.incident.calc;

import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.calc.Rules.CostLine;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** 예상 비용 계산. 숫자는 전부 여기서 나온다 (LLM은 계산하지 않는다) */
public final class CostCalculator {
    private CostCalculator() {}

    /** 사고 직후 예상 (규칙표 base). 규칙표가 없는 사고 종류면 empty */
    public static Optional<Facts> base(IncidentType type, List<Policy> policies) {
        return Rules.get().cost(type).map(p -> facts(p.base(), policies, null));
    }

    /** 퇴원 뒤 선택지 하나의 비용 */
    public static Facts option(Rules.CostOption o, List<Policy> policies) { return facts(o.items(), policies, o.location()); }

    /**
     * 산정특례: 일반 입원의 급여 본인부담 20% 가 5% 로 줄어든다 → 급여 본인부담 금액이 4분의 1.
     * (국민건강보험공단 · 심장·뇌혈관질환은 별도 등록 없이 고시 상황이면 바로 적용, 입원 최대 30일)
     */
    public static final double SEVERE_RATIO = 0.05 / 0.20;

    public static Facts facts(List<CostLine> lines, List<Policy> policies, String location) { return facts(lines, policies, location, false); }

    public static Facts facts(List<CostLine> lines, List<Policy> policies, String location, boolean severe) {
        Rules rules = Rules.get();
        if (severe) lines = lines.stream().map(l -> l.severe()
                ? new CostLine(l.item() + " (산정특례)", Math.round(l.total() * SEVERE_RATIO), l.rule(), l.days(), l.support(), true) : l).toList();
        Policy silson = policies.stream().filter(p -> "SILSON".equals(p.kind()) && p.active()).findFirst().orElse(null);
        List<CostItem> items = new ArrayList<>();
        List<Covered> covered = new ArrayList<>();
        List<Support> supports = new ArrayList<>();
        for (CostLine l : lines) {
            long ins = 0;
            switch (l.rule()) {
                case "SILSON_COVERED", "SILSON_UNCOVERED", "SILSON_OUTPATIENT" -> {
                    if (silson != null) {
                        ins = Math.round(l.total() * silsonRate(l.rule(), silson.silsonGeneration()));
                        covered.add(new Covered(silson.insurer(), "실손 " + silsonLabel(l.rule()) + " · " + l.item(), ins, null));
                    }
                }
                case "CARE_DAY" -> {
                    for (Policy p : policies) for (Coverage c : p.coverages()) {
                        Coverage t = CoverageTagger.tag(c);
                        if (!t.tags().contains(CoverageTagger.CARE_DAY)) continue;
                        boolean excluded = "요양병원".equals(location) && t.tags().contains(CoverageTagger.EXCLUDE_NURSING_HOSPITAL);
                        long a = excluded ? 0 : Math.min(l.total(), c.amount() * l.days());
                        ins += a;
                        covered.add(new Covered(p.insurer(), c.name(), a,
                                excluded ? "요양병원은 보장 안 됨" : won(c.amount()) + " × " + l.days() + "일"));
                    }
                    ins = Math.min(ins, l.total());
                }
                default -> { }
            }
            long sup = 0;
            if (l.support() != null) {
                var rule = rules.supportRule(l.support()).orElse(null);
                if (rule != null) {
                    // 금액이 정해진 제도는 그 금액, 한도만 있는 제도(치매 검사비 등)는 한도까지
                    sup = Math.min(rule.amount() > 0 ? rule.amount() : rule.limit(), l.total() - ins);
                    supports.add(new Support(rule.id(), rule.name(), sup, rule.status(), rule.timing(), Source.of(rule.source())));
                }
            }
            items.add(new CostItem(l.item(), l.total(), ins, sup, l.total() - ins - sup));
        }
        long estimate = items.stream().mapToLong(CostItem::total).sum();
        long insTotal = items.stream().mapToLong(CostItem::insurance).sum();
        long supTotal = items.stream().mapToLong(CostItem::support).sum();
        return new Facts(estimate, List.copyOf(items), List.copyOf(covered), List.copyOf(supports), insTotal, supTotal, estimate - insTotal - supTotal);
    }

    /** 실손 세대별 보장 비율 (자기부담 빼고). 세대를 모르면 4세대로 본다 */
    static double silsonRate(String rule, Integer generation) {
        int g = generation == null ? 4 : generation;
        return switch (rule) {
            case "SILSON_COVERED" -> g <= 1 ? 1.0 : g == 2 ? 0.9 : 0.8;
            case "SILSON_UNCOVERED" -> g <= 1 ? 1.0 : g == 2 ? 0.9 : g == 3 ? 0.8 : 0.7;
            case "SILSON_OUTPATIENT" -> 0.2;
            default -> 0;
        };
    }

    private static String silsonLabel(String rule) {
        return switch (rule) { case "SILSON_COVERED" -> "급여"; case "SILSON_UNCOVERED" -> "비급여"; default -> "통원"; };
    }

    public static String won(long amount) { return String.format("%,d원", amount); }

    /** 2480000 → "248만원" */
    public static String man(long amount) {
        if (amount % 10000 == 0) return String.format("%,d만원", amount / 10000);
        return won(amount);
    }
}
