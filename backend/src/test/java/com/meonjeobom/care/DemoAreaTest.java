package com.meonjeobom.care;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import static org.assertj.core.api.Assertions.assertThat;

/** 관제 시연: 중구 15개 동에 지어낸 관할 가구를 깔아 둔다. 실제 전화는 절대 가지 않는다 (번호·안부전화 시간 없음) */
@SpringBootTest(properties = {"care.auto-call=false"})
@DirtiesContext
class DemoAreaTest {
    @Autowired CareService care;

    @Test
    void 관할_가구가_동마다_깔리고_전화는_가지_않는다() {
        var s = care.snapshot();
        assertThat(s.households().size()).isGreaterThanOrEqualTo(40);
        assertThat(s.households().stream().map(Views.HouseholdView::dong).distinct().count()).isGreaterThanOrEqualTo(15);
        assertThat(s.households()).anyMatch(h -> h.state().equals("CONCERN")).anyMatch(h -> h.state().equals("NORMAL"));
        // 모의 위기정보: 일부 가구에만, 늘 "(모의)"가 붙는다
        assertThat(s.households()).anyMatch(h -> !h.crisis().isEmpty());
        assertThat(s.households().stream().flatMap(h -> h.crisis().stream())).allMatch(c -> c.endsWith("(모의)"));
        for (long id : care.householdIds()) {
            if (id < 9001) continue;
            assertThat(care.phoneOf(id)).isEmpty();
            assertThat(care.callTimes(id)).isEmpty();
            assertThat(care.household(id).lat()).isNotNull();
        }
    }
}
