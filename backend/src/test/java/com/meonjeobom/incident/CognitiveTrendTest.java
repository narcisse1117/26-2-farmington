package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** 계획서 표 8 ① 예방: 대화 패턴 분석을 통한 초조·환각 증세 조기 감지 및 알림 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class CognitiveTrendTest {
    @Autowired IncidentService incidents;
    @Autowired CallWatchAgent watch;
    @Autowired CognitiveTrend trend;

    @BeforeEach
    void clean() { incidents.reset(); trend.reset(); }

    @Test
    void 초조_한_번은_지켜보고_사고를_열지_않는다() {
        watch.hear(1, "어젯밤에 밤새 서성였어");
        assertThat(incidents.openOf(1)).isEmpty();
        assertThat(trend.summary(1).days()).isEqualTo(1);
        assertThat(trend.summary(1).alert()).isFalse();
    }

    @Test
    void 초조가_며칠째_되풀이되면_인지장애_대응을_연다() {
        trend.record(1, "AGITATED", "AI 안부전화", LocalDateTime.now().minusDays(2));
        watch.hear(1, "어젯밤에 밤새 서성였어");
        Incident inc = incidents.openOf(1).orElseThrow();
        assertThat(inc.type()).isEqualTo(IncidentType.COGNITIVE);
        Warning w = (Warning) inc.memo("warning");
        assertThat(w.title()).contains("며칠째");
        assertThat(w.source()).contains("7일 중 2일");
    }

    @Test
    void 지난주보다_늘면_늘고_있다고_알린다() {
        LocalDateTime now = LocalDateTime.now();
        trend.record(1, "CONFUSED", "AI 안부전화", now.minusDays(9));
        trend.record(1, "CONFUSED", "AI 안부전화", now.minusDays(1));
        trend.record(1, "HALLUC", "말벗 봄이 대화", now.minusDays(3));
        trend.record(1, "CONFUSED", "AI 안부전화", now.minusDays(5));
        CognitiveTrend.Summary s = trend.summary(1);
        assertThat(s.days()).isEqualTo(3);
        assertThat(s.lastWeekDays()).isEqualTo(1);
        assertThat(s.alert()).isTrue();
        assertThat(s.text()).contains("7일 중 3일").contains("늘고 있어요");
    }

    @Test
    void 인지장애_예방_줄은_대화_패턴을_보이고_무관한_장소는_빼다() {
        trend.record(1, "CONFUSED", "AI 안부전화", LocalDateTime.now().minusDays(2));
        long id = incidents.open(1, 101, IncidentType.COGNITIVE, "같은 말을 반복하세요", null).incidentId();
        incidents.await(id);
        IncidentView v = incidents.view(id);
        AgentLane prevent = v.agents().stream().filter(a -> a.agent() == AgentKind.PREVENT).findFirst().orElseThrow();
        assertThat(prevent.findings()).anyMatch(f -> f.text().startsWith("대화 패턴 · ") && f.source().label().contains("코드가 셈"));
        assertThat(prevent.findings()).noneMatch(f -> f.text().startsWith("한파쉼터") || f.text().contains("보행사고"));
    }
}
