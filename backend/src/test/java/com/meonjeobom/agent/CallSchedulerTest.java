package com.meonjeobom.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.care.CareException;
import com.meonjeobom.care.CareService;
import com.meonjeobom.event.SseHub;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 자녀 앱에서 정한 시각에 한 번만 건다 (실제 전화 없이) */
class CallSchedulerTest {
    final WeatherCallTest.FakeVoice voice = new WeatherCallTest.FakeVoice();
    final CareService care = new CareService(new SseHub());
    final CheckAgent agent = new CheckAgent(voice, new CallSummarizer(new ObjectMapper(), "", "m"), "010-0000-0000", care, 10);
    final CallScheduler scheduler = new CallScheduler(agent, care, true, 1);

    @Test
    void 시간을_안정하면_안건다() {
        assertThat(care.callTimes(1)).isEmpty();
        scheduler.tick(LocalDateTime.of(2026, 12, 18, 21, 0));
        assertThat(voice.scripts).isEmpty();
    }

    @Test
    void 정한_시각에_한번만() {
        care.setCallTimes(1, List.of("21:00", "07:00"));
        assertThat(care.callTimes(1)).containsExactly("07:00", "21:00");
        scheduler.tick(LocalDateTime.of(2026, 12, 18, 20, 59, 50));
        assertThat(voice.scripts).isEmpty();
        scheduler.tick(LocalDateTime.of(2026, 12, 18, 21, 0, 5));
        scheduler.tick(LocalDateTime.of(2026, 12, 18, 21, 0, 25)); // 같은 분에 또 확인해도 한 번
        assertThat(voice.scripts).hasSize(1);
        assertThat(care.householdLog(1)).anyMatch(e -> e.text().contains("21:00 정해진 안부전화"));
    }

    @Test
    void 잘못된_시각은_거절() {
        assertThatThrownBy(() -> care.setCallTimes(1, List.of("9시"))).isInstanceOf(CareException.class);
        assertThatThrownBy(() -> care.setCallTimes(1, List.of("06:00", "09:00", "12:00", "18:00", "21:00")))
                .hasMessageContaining("4번");
    }
}
