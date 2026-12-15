package com.meonjeobom.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.care.CareService;
import com.meonjeobom.care.Weather;
import com.meonjeobom.event.SseHub;
import com.meonjeobom.external.VoiceCallPort;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 특보 날: 대본 고르기, 안 받으면 다시 걸기 예약 (실제 전화 없이) */
class WeatherCallTest {

    static class FakeVoice implements VoiceCallPort {
        final List<Script> scripts = new ArrayList<>();
        CallResult next;
        public boolean ready() { return true; }
        public String startCall(String to) { return startCall(to, Script.NORMAL); }
        public String startCall(String to, Script script) { scripts.add(script); return "CA" + scripts.size(); }
        public CallResult fetch(String callId) { return next; }
    }

    final FakeVoice voice = new FakeVoice();
    final CareService care = new CareService(new SseHub());
    final CheckAgent agent = new CheckAgent(voice, new CallSummarizer(new ObjectMapper(), "", "m"), "010-0000-0000", care, 10);

    void weather(Weather.Kind k) { care.weatherChanged(new Weather(k, "경보", null, "시연", LocalDateTime.now())); }

    @Test
    void 대본_고르기() {
        weather(Weather.Kind.COLD);
        assertThat(agent.call(1).script()).isEqualTo("한파 대본");
        assertThat(voice.scripts).containsExactly(VoiceCallPort.Script.COLD);
    }

    @Test
    void 특보없으면_평소대본_다시걸기없음() {
        agent.call(1);
        voice.next = new VoiceCallPort.CallResult("CA1", "no-answer", 0, null, null, null);
        agent.poll();
        assertThat(voice.scripts).containsExactly(VoiceCallPort.Script.NORMAL);
        assertThat(care.householdLog(1)).noneMatch(e -> e.text().contains("다시 걸기"));
    }

    @Test
    void 특보날_안받으면_다시걸기_예약() {
        weather(Weather.Kind.COLD);
        agent.call(1);
        voice.next = new VoiceCallPort.CallResult("CA1", "no-answer", 0, null, null, null);
        agent.poll();
        assertThat(care.householdLog(1)).anyMatch(e -> e.actor().equals("대응") && e.text().contains("10분 뒤 다시 걸기"));
        assertThat(voice.scripts).hasSize(1); // 10분 전에는 걸지 않음
    }
}
