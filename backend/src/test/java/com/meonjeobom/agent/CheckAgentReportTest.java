package com.meonjeobom.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.care.CareService;
import com.meonjeobom.event.SseHub;
import com.meonjeobom.external.VoiceCallPort;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 통화가 끝나면 관제(CareService)로 결과가 넘어가는지 (실제 전화 없이) */
class CheckAgentReportTest {

    static class FakeVoice implements VoiceCallPort {
        CallResult next;
        public boolean ready() { return true; }
        public String startCall(String to) { return "CA1"; }
        public CallResult fetch(String callId) { return next; }
    }

    final FakeVoice voice = new FakeVoice();
    final CareService care = new CareService(new SseHub());
    final CheckAgent agent = new CheckAgent(voice, new CallSummarizer(new ObjectMapper(), "", "m"), "010-0000-0000", care);

    @Test
    void 하루에_정한_횟수보다_많이_걸지_않는다() throws Exception {
        var f = CheckAgent.class.getDeclaredField("dailyMax");
        f.setAccessible(true);
        f.setInt(agent, 2);
        var cool = CheckAgent.class.getDeclaredField("records");
        cool.setAccessible(true);
        agent.call(1);
        ((java.util.Deque<?>) cool.get(agent)).clear(); // 1분 쿨다운은 건너뛰고
        agent.call(1);
        ((java.util.Deque<?>) cool.get(agent)).clear();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> agent.call(1)).isInstanceOf(CheckAgent.TooSoon.class).hasMessageContaining("오늘은 2번");
        agent.call(2); // 다른 부모님은 따로 센다
    }

    @Test
    void 안받으면_무응답_확인건() {
        agent.call(1);
        voice.next = new VoiceCallPort.CallResult("CA1", "ringing", null, null, null, null);
        agent.poll();
        assertThat(care.openCaseOf(1)).isEmpty();
        voice.next = new VoiceCallPort.CallResult("CA1", "no-answer", 0, null, null, null);
        agent.poll();
        assertThat(care.openCaseOf(1).orElseThrow().kind()).isEqualTo("NO_ANSWER");
        agent.poll(); // 두 번 넘기지 않음
        assertThat(care.householdLog(1).stream().filter(e -> e.text().contains("받지 않으심")).count()).isEqualTo(1);
    }

    @Test
    void 부모님이_넘어졌다고_하면_요약_전에_119() {
        agent.call(1);
        voice.next = new VoiceCallPort.CallResult("CA1", "completed", 40, null, List.of(
                new VoiceCallPort.Line("speaker_0", "안녕하세요, 혹시 넘어지신 적은 없으세요?"),
                new VoiceCallPort.Line("speaker_1", "아까 화장실에서 넘어졌는데 못 일어나겠어")), null);
        agent.poll();
        var c = care.openCaseOf(1).orElseThrow();
        assertThat(c.kind()).isEqualTo("ACCIDENT");
        assertThat(c.stage()).isEqualTo("EMERGENCY");
    }

    @Test
    void AI_질문에_든_말은_무시하고_정상이면_평소와같음() {
        agent.call(1);
        voice.next = new VoiceCallPort.CallResult("CA1", "completed", 40, null, List.of(
                new VoiceCallPort.Line("speaker_0", "혹시 넘어지신 적은 없으세요?"),
                new VoiceCallPort.Line("speaker_1", "아니 없어, 잘 지내")),
                new VoiceCallPort.Summary("잘 지내심", List.of(), "positive"));
        agent.poll();
        assertThat(care.openCaseOf(1)).isEmpty();
        assertThat(care.parentStatus(1).status()).isEqualTo("평소와 같음");
    }
}
