package com.meonjeobom.incident;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.calc.*;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 계산 기준 숫자 (docs/PLAN.md 2절, demo/fracture.json 의 expected) 와 똑같이 나오는지 */
class CalcTest {
    static final ObjectMapper JSON = new ObjectMapper();

    static JsonNode demo() throws Exception { return JSON.readTree(CalcTest.class.getResourceAsStream("/demo/fracture.json")); }

    static List<Policy> policies() throws Exception {
        List<Policy> out = new ArrayList<>();
        long id = 1;
        for (JsonNode p : demo().get("policies")) {
            List<Coverage> cov = new ArrayList<>();
            for (JsonNode c : p.get("coverages")) cov.add(new Coverage(c.get("name").asText(), c.get("amount").asLong(), c.get("unit").asText(), List.of()));
            out.add(new Policy(id++, p.get("insurer").asText(), p.get("product").asText(), p.get("version").asText(), p.get("kind").asText(),
                    p.has("silsonGeneration") ? p.get("silsonGeneration").asInt() : null, null, true, p.path("coverageCount").asInt(cov.size()), cov, "demo"));
        }
        return out;
    }

    @Test
    void 골절_예상_비용이_기준_숫자와_같다() throws Exception {
        Facts f = CostCalculator.base(IncidentType.FRACTURE, policies()).orElseThrow();
        JsonNode e = demo().get("expected");
        assertThat(f.estimate()).isEqualTo(e.get("estimate").asLong()).isEqualTo(4_200_000);
        assertThat(f.insuranceTotal()).isEqualTo(e.get("insurance").asLong()).isEqualTo(2_100_000);
        assertThat(f.supportTotal()).isEqualTo(e.get("support").asLong()).isEqualTo(300_000);
        assertThat(f.net()).isEqualTo(e.get("net").asLong()).isEqualTo(1_800_000);
        int i = 0;
        for (JsonNode it : e.get("costItems")) {
            CostItem c = f.items().get(i++);
            assertThat(c.item()).isEqualTo(it.get("item").asText());
            assertThat(c.total()).isEqualTo(it.get("total").asLong());
            assertThat(c.insurance()).isEqualTo(it.get("insurance").asLong());
            assertThat(c.support()).isEqualTo(it.get("support").asLong());
            assertThat(c.self()).isEqualTo(it.get("self").asLong());
        }
    }

    @Test
    void 보험이_없으면_보험_0으로_계산한다() {
        Facts f = CostCalculator.base(IncidentType.FRACTURE, List.of()).orElseThrow();
        assertThat(f.insuranceTotal()).isZero();
        assertThat(f.net()).isEqualTo(4_200_000 - 300_000);
    }

    @Test
    void 결정_카드_A는_248만_B는_96만() throws Exception {
        var plan = Rules.get().cost(IncidentType.FRACTURE).orElseThrow();
        Facts a = CostCalculator.option(plan.options().get(0), policies());
        Facts b = CostCalculator.option(plan.options().get(1), policies());
        assertThat(a.net()).isEqualTo(2_480_000);
        assertThat(b.net()).isEqualTo(960_000);
        // A는 간병인 일당이 요양병원 제외라 0
        assertThat(a.insurance()).anyMatch(c -> c.amount() == 0 && "요양병원은 보장 안 됨".equals(c.note()));
    }

    @Test
    void 요양병원_제외_담보가_있으면_충돌() throws Exception {
        assertThat(ConflictDetector.detect("요양병원", policies())).isPresent();
        assertThat(ConflictDetector.detect("집", policies())).isEmpty();
        assertThat(ConflictDetector.detect("요양병원", List.of())).isEmpty();
    }

    @Test
    void 간병_반영_분담은_75_30_75() {
        var family = List.of(new Guardian(101, "김민지", "딸", null, null, null), new Guardian(102, "김민수", "아들", null, null, null),
                new Guardian(103, "김민서", "딸", null, null, null));
        var contrib = List.of(new Contribution(102, "김민수", "CARE_DAY", 2, null, SplitCalculator.worth("CARE_DAY", 2, null)),
                new Contribution(103, "김민서", "VISIT", null, null, 0));
        Split s = SplitCalculator.split("CARE_WEIGHTED", 1_800_000, family, contrib);
        assertThat(s.plan()).extracting(SplitShare::amount).containsExactly(750_000L, 300_000L, 750_000L);
        assertThat(s.plan().stream().mapToLong(SplitShare::amount).sum()).isEqualTo(1_800_000);
        Split eq = SplitCalculator.split("EQUAL", 1_800_000, family, contrib);
        assertThat(eq.plan()).extracting(SplitShare::amount).containsExactly(600_000L, 600_000L, 600_000L);
    }

    @Test
    void 담보_이름에서_뜻을_읽는다() {
        assertThat(CoverageTagger.tags("질병 입원 간병인 사용일당(1일이상)(요양병원 제외)")).contains("CARE_DAY", "EXCLUDE_NURSING_HOSPITAL");
        assertThat(CoverageTagger.tags("간호·간병통합서비스 입원일당")).containsExactly("INTEGRATED_WARD");
        assertThat(CoverageTagger.tags("질병 입원 수술비Ⅳ(당일입원 제외)")).contains("DISEASE_SURGERY");
    }
}
