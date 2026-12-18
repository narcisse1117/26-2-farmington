package com.meonjeobom.ops;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

/** .env 는 properties 로 읽히므로 DEMO_MODE 키가 demo.mode 로 이어져야 시연 모드가 켜진다 */
@SpringBootTest(properties = {"DEMO_MODE=true", "care.auto-call=false"})
class DemoModeConfigTest {
    @Value("${demo.mode:false}") boolean demoMode;

    @Test
    void env의_DEMO_MODE가_demo_mode로_이어진다() {
        assertThat(demoMode).isTrue();
    }
}
