package com.meonjeobom.incident.calc;

import com.meonjeobom.incident.Model.Coverage;
import com.meonjeobom.incident.Model.Policy;

import java.util.List;
import java.util.Optional;

/** 에이전트 결과끼리 부딪히는 곳을 코드로 찾는다 */
public final class ConflictDetector {
    private ConflictDetector() {}

    public record Conflict(String why, String coverage, String insurer) {}

    /** 치료·회복이 요양병원을 권했는데 간병인 일당 담보가 '요양병원 제외'면 비용이 크게 달라진다 → 가족이 골라야 함 */
    public static Optional<Conflict> detect(String recommendedLocation, List<Policy> policies) {
        if (!"요양병원".equals(recommendedLocation)) return Optional.empty();
        for (Policy p : policies) for (Coverage c : p.coverages()) {
            List<String> tags = CoverageTagger.tag(c).tags();
            if (tags.contains(CoverageTagger.CARE_DAY) && tags.contains(CoverageTagger.EXCLUDE_NURSING_HOSPITAL))
                return Optional.of(new Conflict(
                        "치료·회복 에이전트는 요양병원을 권해요. 그런데 비용 에이전트가 보니 어머님 간병인 일당 담보는 요양병원 제외예요.",
                        c.name(), p.insurer()));
        }
        return Optional.empty();
    }
}
