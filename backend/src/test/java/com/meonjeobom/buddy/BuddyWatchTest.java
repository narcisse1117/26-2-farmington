package com.meonjeobom.buddy;

import com.meonjeobom.incident.IncidentService;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import static org.assertj.core.api.Assertions.assertThat;

/** 계획서: 전화와 챗봇은 같은 대화 분석 엔진. 말벗 봄이 대화에서도 안부전화 에이전트와 같은 위험 신호 판정 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class BuddyWatchTest {
    @Autowired BuddyService buddy;
    @Autowired IncidentService incidents;

    @BeforeEach
    void clean() { incidents.reset(); buddy.reset(); }

    @Test
    void 대화에서_뇌출혈_의심_신호를_들으면_119를_먼저_안내하고_사고를_연다() {
        var v = buddy.say(1, "머리가 깨질 듯 아프고 어지러워. 아침엔 토했어. 뒷목도 너무 뻐근하네");
        assertThat(v.emergency()).isTrue();
        assertThat(v.messages().get(v.messages().size() - 1).text()).contains("119");
        IncidentView inc = incidents.openView(1).orElseThrow();
        assertThat(inc.warning().title()).isEqualTo("뇌졸중·뇌출혈 의심 신호");
        assertThat(inc.warning().via()).isEqualTo("말벗 봄이 대화");
        assertThat(inc.timeline()).anyMatch(t -> t.text().startsWith("대화에서 들은 말"));
        // 관제에는 증상 없이
        IncidentView ops = incidents.allForOps().get(0);
        assertThat(ops.timeline()).noneMatch(t -> t.text().contains("뒷목") || t.text().contains("어지러"));
    }

    @Test
    void 가벼운_말은_사고를_열지_않는다() {
        var v = buddy.say(1, "아침에 좀 어지러웠어");
        assertThat(v.emergency()).isFalse();
        assertThat(incidents.openOf(1)).isEmpty();
    }
}
