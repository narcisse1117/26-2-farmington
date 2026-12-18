package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.push.Notifier;
import com.meonjeobom.recovery.RecoveryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** 계획서 표 8 ② 예방: 활동 데이터 기반 통증 전조 증상(수면 장애 등) 추적 모니터링 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class PrecursorTrendTest {
    @Autowired IncidentService incidents;
    @Autowired CallWatchAgent watch;
    @Autowired PrecursorTrend trend;
    @Autowired CognitiveTrend cognitive;
    @Autowired Notifier notifier;
    @Autowired RecoveryService recovery;

    @BeforeEach
    void clean() { incidents.reset(); trend.reset(); cognitive.reset(); notifier.reset(); }

    @Test
    void 수면_문제_한_번은_살펴보기만_하고_인지_신호로_세지_않는다() {
        watch.hear(1, "요즘 밤에 잠을 잘 못 자");
        assertThat(trend.summary(1).days()).isEqualTo(1);
        assertThat(trend.summary(1).alert()).isFalse();
        assertThat(cognitive.summary(1).days()).isZero();
        assertThat(incidents.openOf(1)).isEmpty();
    }

    @Test
    void 일주일에_3일이면_사고를_열기_전에_가족에게_먼저_알린다() {
        trend.record(1, "SLEEP", "AI 안부전화", LocalDateTime.now().minusDays(3));
        trend.record(1, "HEADACHE", "AI 안부전화", LocalDateTime.now().minusDays(1));
        watch.hear(1, "어젯밤에 한숨도 못 잤어");
        assertThat(trend.summary(1).alert()).isTrue();
        assertThat(incidents.openOf(1)).isEmpty();
        assertThat(notifier.recent()).anySatisfy(s -> {
            assertThat(s.push().title()).contains("몸 상태 주의");
            assertThat(s.to()).hasSize(3);
        });
    }

    @Test
    void 부모님_앱_아파요도_전조로_센다() {
        recovery.record(1, "FEEL", "아파요", true);
        assertThat(trend.summary(1).byCode()).containsKey("PAIN");
    }

    @Test
    void 급성통증이_열리면_예방_에이전트가_며칠_전_전조를_같이_보인다() {
        LocalDateTime now = LocalDateTime.now();
        trend.record(1, "SLEEP", "AI 안부전화", now.minusDays(4));
        trend.record(1, "SLEEP", "말벗 봄이 대화", now.minusDays(2));
        trend.record(1, "HEADACHE", "AI 안부전화", now.minusDays(1));
        long id = incidents.open(1, 101, IncidentType.ACUTE, "머리가 아프다고 하세요", null).incidentId();
        incidents.await(id);
        IncidentView v = incidents.view(id);
        AgentLane prevent = v.agents().stream().filter(a -> a.agent() == AgentKind.PREVENT).findFirst().orElseThrow();
        assertThat(prevent.findings()).anyMatch(f -> f.text().startsWith("며칠 전부터 · ") && f.text().contains("7일 중 3일") && f.text().contains("수면 문제 2일"));
    }
}
