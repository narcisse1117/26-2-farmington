package com.meonjeobom.incident.calc;

import com.meonjeobom.incident.Model.*;

import java.util.ArrayList;
import java.util.List;

/**
 * 분담안 계산. AI는 금액을 정하지 않는다.
 * EQUAL: 똑같이 나눈다.
 * CARE_WEIGHTED(간병 반영): 똑같이 나눈 뒤, 간병·선납 등 이미 한 몫(worth)만큼 그 사람 몫에서 빼고, 뺀 금액은 나머지가 똑같이 나눠 맡는다.
 */
public final class SplitCalculator {
    private SplitCalculator() {}

    public static final long CARE_DAY_WORTH = 150_000;

    public static Split split(String method, long net, List<Guardian> family, List<Contribution> contributions) {
        int n = family.size();
        if (n == 0) throw new IllegalArgumentException("가족이 없음");
        boolean weighted = !"EQUAL".equals(method);
        long equal = net / n;
        long[] share = new long[n];
        long moved = 0;
        int light = 0;
        for (int i = 0; i < n; i++) {
            long id = family.get(i).id();
            long worth = weighted ? contributions.stream().filter(c -> c.guardianId() == id).mapToLong(Contribution::worth).sum() : 0;
            long cut = Math.min(equal, worth);
            share[i] = equal - cut;
            moved += cut;
            if (cut > 0) light++;
        }
        int others = n - light;
        List<SplitShare> plan = new ArrayList<>();
        long sum = 0;
        for (int i = 0; i < n; i++) {
            long id = family.get(i).id();
            boolean cutOne = share[i] < equal;
            long amount = share[i] + (cutOne || others == 0 ? 0 : moved / others);
            plan.add(new SplitShare(id, family.get(i).name(), amount));
            sum += amount;
        }
        // 나눗셈 나머지(원 단위)는 첫 사람에게
        if (sum != net && others > 0) {
            for (int i = 0; i < n; i++) if (share[i] == equal) {
                SplitShare s = plan.get(i);
                plan.set(i, new SplitShare(s.guardianId(), s.name(), s.amount() + (net - sum)));
                break;
            }
        }
        String explain;
        if (!weighted || moved == 0) explain = n + "명이 " + CostCalculator.man(equal) + "씩 똑같이 나눴어요.";
        else {
            StringBuilder who = new StringBuilder();
            for (Contribution c : contributions) if (c.worth() > 0) {
                if (who.length() > 0) who.append(", ");
                who.append(c.name()).append("님이 한 ").append(kindLabel(c)).append("(").append(CostCalculator.man(c.worth())).append(" 상당)");
            }
            explain = n + "명이 " + CostCalculator.man(equal) + "씩에서 시작해, " + who + "을 빼고 나머지가 나눠 맡았어요.";
        }
        return new Split(weighted ? "CARE_WEIGHTED" : "EQUAL", List.copyOf(plan), List.of(), "PROPOSED", explain);
    }

    public static long worth(String kind, Integer days, Long amount) {
        return switch (kind) {
            case "CARE_DAY" -> CARE_DAY_WORTH * (days == null ? 0 : days);
            case "PAID" -> amount == null ? 0 : amount;
            default -> 0;
        };
    }

    private static String kindLabel(Contribution c) {
        return switch (c.kind()) { case "CARE_DAY" -> "간병 " + c.days() + "일"; case "PAID" -> "먼저 낸 돈"; default -> "병원 동행"; };
    }
}
