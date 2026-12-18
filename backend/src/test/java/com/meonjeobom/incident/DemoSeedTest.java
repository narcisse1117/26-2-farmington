package com.meonjeobom.incident;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 시연 모드가 꺼져 있어도(실시간 병상·Gemini 사용) 시연 가구에는 지난주 예시 기록이 있어야 '며칠 전부터' 장면이 나온다 */
class DemoSeedTest {
    @Test
    void 시연_모드가_꺼져도_시연_가구에는_예시_기록이_있다() {
        assertThat(new PrecursorTrend(false).summary(1).days()).isEqualTo(3);
        assertThat(new CognitiveTrend(false).summary(1).days()).isGreaterThan(0);
        assertThat(new PrecursorTrend(false).summary(2).days()).isZero();   // 다른 가구에는 넣지 않는다
    }
}
