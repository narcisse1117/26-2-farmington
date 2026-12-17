package com.meonjeobom.incident;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import static org.assertj.core.api.Assertions.assertThat;

/** 평가 문장 30개: 낱말 규칙만으로 표준어는 다 맞히고, 부정·일상 문장에서 오탐 0. 사투리는 AI 몫 (키가 있으면 같은 API로 비교) */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class RedFlagEvalTest {
    @Autowired CallWatchAgent watch;
    @Autowired IncidentService incidents;

    @Test
    void 규칙만으로_표준어_15개와_부정_5개를_맞힌다() {
        incidents.reset();
        var e = watch.evaluate(1);
        assertThat(e.aiUsed()).isFalse();
        var std = e.groups().stream().filter(g -> g.group().equals("standard")).findFirst().orElseThrow();
        var neg = e.groups().stream().filter(g -> g.group().equals("negative")).findFirst().orElseThrow();
        var dia = e.groups().stream().filter(g -> g.group().equals("dialect")).findFirst().orElseThrow();
        assertThat(std.total()).isEqualTo(15);
        assertThat(std.rulesOk()).isEqualTo(15);
        assertThat(neg.rulesOk()).isEqualTo(5);
        assertThat(dia.total()).isEqualTo(10);
        assertThat(dia.rulesOk()).isEqualTo(1);       // 사투리는 낱말 규칙이 거의 못 잡음 → Gemini 가 근거와 함께 보탤 자리
        // 5대 사고 분별 15문장: 규칙만으로 표준어 12개, 사투리 3개는 Gemini 몫
        var five = e.groups().stream().filter(g -> g.group().equals("five")).findFirst().orElseThrow();
        assertThat(five.total()).isEqualTo(15);
        assertThat(five.rulesOk()).isEqualTo(12);
        assertThat(incidents.openOf(1)).isEmpty();    // 평가는 사고를 열지 않는다
    }
}
