package com.meonjeobom.incident;

import com.meonjeobom.incident.Model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 심리고립 예방 (계획서 표 8 ⑤): 동네 위험도 + 생활 신호가 끊긴 시간 → 사고를 열기 전에 가족에게 '안부 주의' */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class IsolationWatchTest {
    @Autowired IsolationWatch watch;
    @Autowired IncidentService incidents;
    @Autowired LifeSignals signals;

    @BeforeEach
    void clean() { incidents.reset(); watch.reset(); signals.reset(); }

    @Test
    void 좌표로_행정동을_찾고_서울_안_순위를_낸다() {
        var d = watch.dongRisk(37.5577, 127.0074);   // 다산동 근처 (시연 어머님)
        assertThat(d).isNotNull();
        assertThat(d.gu()).isEqualTo("중구");
        assertThat(d.topPct()).isBetween(1, 100);
        assertThat(d.text()).contains("상위").contains("%");
        assertThat(watch.dongRisk(null, null)).isNull();
    }

    @Test
    void 기준은_기본_3일_동네_위험_높음과_위기정보면_하루씩_앞당긴다() {
        var high = new IsolationWatch.DongRisk("중구", "가동", 1, 10, 3, .3, 5, IsolationWatch.Level.HIGH, "");
        var low = new IsolationWatch.DongRisk("중구", "나동", 1, 10, 1, .1, 80, IsolationWatch.Level.LOW, "");
        assertThat(IsolationWatch.limitHours(low, List.of())).isEqualTo(72);
        assertThat(IsolationWatch.limitHours(high, List.of())).isEqualTo(48);
        assertThat(IsolationWatch.limitHours(high, List.of("단전"))).isEqualTo(24);
        assertThat(IsolationWatch.limitHours(null, List.of("단전", "체납"))).isEqualTo(48);
    }

    @Test
    void 신호가_기준을_넘게_끊기면_안부_주의_사고는_열지_않는다() {
        signals.saw(1, "말벗 봄이 대화", LocalDateTime.now().minusHours(2));
        assertThat(watch.check(1).watch()).isFalse();

        var c = watch.demoQuiet(80);
        assertThat(c.watch()).isTrue();
        assertThat(c.sentAt()).isNotNull();
        assertThat(c.message()).contains("안부 주의").contains("3일째");
        assertThat(c.reasons()).anyMatch(r -> r.startsWith("생활 신호가 3일 끊김"));
        assertThat(incidents.openOf(1)).isEmpty();
        assertThat(watch.forOps()).singleElement().satisfies(r -> {
            assertThat(r.watch()).isTrue();
            assertThat(r.toString()).doesNotContain("김순자");
        });
        for (String t : c.reasons()) assertThat(t).doesNotContainPattern("고립|고독");
    }

    @Test
    void 예방_에이전트가_사고_뒤_다음엔_먼저_알아채기를_정한다() {
        long id = incidents.open(1, 101, IncidentType.ISOLATION, "사흘째 전화를 안 받으세요", null).incidentId();
        incidents.await(id);
        incidents.reached(id, 102);
        incidents.await(id);
        AgentLane prevent = incidents.view(id).agents().stream().filter(a -> a.agent() == AgentKind.PREVENT).findFirst().orElseThrow();
        assertThat(prevent.headline()).startsWith("다음엔 먼저 알아챌게요");
        assertThat(prevent.findings()).anyMatch(f -> f.text().startsWith("동네 · "))
                .anyMatch(f -> f.text().startsWith("먼저 알아채기 · "))
                .anyMatch(f -> f.text().contains("129"));
    }
}
