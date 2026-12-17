package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.calc.RedFlagRules;
import com.meonjeobom.incident.calc.RedFlagRules.Level;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 계획서 5대 사고: 안부전화·봄이 대화에서 들은 말로 어떤 사고 대응이 필요한지 분별한다 (진단이 아니라 대응 분별).
 * 판정은 코드 규칙, AI는 단서와 근거 구절만. 응급(급성통증·낙상·길 잃음)은 바로, 기억·고립은 '오늘 챙길 일'로 연다.
 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class AccidentFiveTest {
    @Autowired CallWatchAgent watch;
    @Autowired IncidentService incidents;

    @BeforeEach
    void clean() { incidents.reset(); }

    static RedFlagRules.Result j(String s) { return RedFlagRules.judge(s); }

    @Test
    void 규칙이_다섯_사고를_분별한다() {
        assertThat(j("머리가 깨질 듯 아프고 어지러워. 아침엔 토했어. 뒷목도 뻐근해")).extracting(RedFlagRules.Result::level, RedFlagRules.Result::type)
                .containsExactly(Level.EMERGENCY, "ACUTE");
        assertThat(j("화장실에서 넘어져서 못 일어나겠어")).extracting(RedFlagRules.Result::level, RedFlagRules.Result::type)
                .containsExactly(Level.EMERGENCY, "FRACTURE");
        assertThat(j("여기가 어딘지 모르겠어. 집에 가는 길을 모르겠네")).extracting(RedFlagRules.Result::level, RedFlagRules.Result::type)
                .containsExactly(Level.EMERGENCY, "MISSING");
        assertThat(j("오늘이 며칠인지 모르겠어. 요즘 깜빡깜빡해")).extracting(RedFlagRules.Result::level, RedFlagRules.Result::type)
                .containsExactly(Level.URGENT, "COGNITIVE");
        assertThat(j("요즘 아무도 안 와서 외로워. 밥 먹기도 싫어")).extracting(RedFlagRules.Result::level, RedFlagRules.Result::type)
                .containsExactly(Level.URGENT, "ISOLATION");
        RedFlagRules.Result crisis = j("요즘은 그냥 죽고 싶다는 생각이 들어");
        assertThat(crisis.type()).isEqualTo("ISOLATION");
        assertThat(crisis.level()).isEqualTo(Level.URGENT);
        assertThat(crisis.action()).contains("109");
        // 아니라고 한 말·가벼운 말
        assertThat(j("안 넘어졌어. 괜찮아").level()).isEqualTo(Level.NONE);
        assertThat(j("어제 좀 미끄러질 뻔했어").level()).isNotEqualTo(Level.EMERGENCY);
    }

    @Test
    void 낙상이면_외상골절_사고를_열고_119() {
        watch.hear(1, "화장실에서 넘어져서 못 일어나겠어");
        IncidentView v = incidents.openView(1).orElseThrow();
        assertThat(v.type()).isEqualTo("FRACTURE");
        assertThat(v.warning().title()).isEqualTo("낙상·골절 의심 신호");
        assertThat(v.warning().action()).contains("119");
        assertThat(incidents.seniorView(1).orElseThrow().alert()).contains("119");
    }

    @Test
    void 길을_잃으셨으면_실종_대응을_열고_119가_아니라_위치부터() {
        watch.hear(1, "여기가 어딘지 모르겠어. 집에 가는 길을 모르겠네");
        IncidentView v = incidents.openView(1).orElseThrow();
        assertThat(v.type()).isEqualTo("MISSING");
        assertThat(v.warning().action()).contains("112");
        assertThat(incidents.seniorView(1).orElseThrow().alert()).doesNotContain("119");
        assertThat(v.orchestrator().trigger()).contains("안전실종");
    }

    @Test
    void 외로움과_의욕_저하는_심리고립을_열고_오늘_연락() {
        watch.hear(1, "요즘 아무도 안 와서 외로워. 밥 먹기도 싫어");
        IncidentView v = incidents.openView(1).orElseThrow();
        assertThat(v.type()).isEqualTo("ISOLATION");
        assertThat(v.timeline()).anyMatch(t -> t.who().equals("안부전화 에이전트") && t.text().startsWith("통화에서 들은 말"));
    }

    @Test
    void 가벼운_신호는_사고를_열지_않는다() {
        watch.hear(1, "요즘 좀 외로워");
        assertThat(incidents.openOf(1)).isEmpty();
    }
}
