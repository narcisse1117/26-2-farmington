package com.meonjeobom.buddy;

import com.meonjeobom.care.CareService;
import com.meonjeobom.incident.IncidentService;
import com.meonjeobom.incident.data.Profiles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 말벗 봄이: 안부전화와 이어지기 · 긴급 · '전해 줘' · 추세 관찰. demo.mode 라 Gemini 없이 정해진 문장으로 답한다 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class BuddyFlowTest {
    @Autowired BuddyService buddy;
    @Autowired ParentMemory memory;
    @Autowired CareService care;
    @Autowired IncidentService incidents;
    @Autowired Profiles profiles;

    @BeforeEach
    void clean() {
        buddy.reset();
        memory.reset();
        care.reset();
        incidents.reset();
    }

    @Test
    void 안부전화에서_한_말로_먼저_말을_건다_그리고_다음_통화_안내가_생긴다() {
        memory.add(1, ParentMemory.Source.CALL, "아침 식사 하심, 무릎이 쑤신다고 하심", List.of("무릎 통증"));
        var v = buddy.open(1);
        assertThat(v.messages().get(0).text()).contains("무릎 통증");

        buddy.say(1, "요즘 잠이 잘 안 와");
        String brief = memory.callBrief(1);
        assertThat(brief).contains("무릎 통증").contains("잠").contains("말벗 대화");
    }

    @Test
    void 확인_단계는_전해_줘를_눌러야만_자녀에게_간다() {
        var v = buddy.say(1, "무릎이 너무 쑤셔");
        assertThat(v.quick()).containsExactly("응, 전해 줘", "괜찮아");
        assertThat(v.pendingRelay()).contains("무릎이 너무 쑤셔");
        assertThat(buddy.relays(1)).isEmpty();

        buddy.relay(1, null);
        assertThat(buddy.relays(1)).hasSize(1);
        assertThat(buddy.relays(1).get(0).kind()).isEqualTo("전할 말");

        buddy.say(1, "허리도 아파");
        buddy.decline(1);
        assertThat(buddy.relays(1)).hasSize(1); // '괜찮아'면 안 보낸다
    }

    @Test
    void 넘어졌다고_하면_바로_사고가_열린다() {
        var v = buddy.say(1, "화장실에서 넘어졌어");
        assertThat(v.emergency()).isTrue();
        assertThat(buddy.relays(1).get(0).kind()).isEqualTo("긴급");
        assertThat(incidents.openOf(1)).isPresent();
    }

    @Test
    void 고립_신호는_7일에_3번이고_동의가_있을_때만_관찰로_간다() {
        profiles.saveConsent(1, null, null, false);
        for (int i = 0; i < 3; i++) buddy.say(1, "아무도 안 와서 외로워");
        assertThat(buddy.relays(1)).isEmpty(); // 동의 없음

        buddy.reset();
        memory.reset();
        profiles.saveConsent(1, null, null, true);
        buddy.say(1, "외로워");
        buddy.say(1, "혼자라 심심해");
        assertThat(buddy.relays(1)).isEmpty(); // 아직 2번
        buddy.say(1, "말할 사람이 없어");
        var r = buddy.relays(1);
        assertThat(r).hasSize(1);
        assertThat(r.get(0).kind()).isEqualTo("관찰");
        assertThat(r.get(0).text()).contains("3번").contains("진단은 아니에요");
    }
}
