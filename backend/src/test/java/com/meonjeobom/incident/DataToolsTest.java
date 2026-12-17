package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** 받아 둔 공공데이터를 에이전트가 쓴다: 119안전센터, 한파쉼터(겨울), 정신건강 기관 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class DataToolsTest {
    @Autowired IncidentService incidents;

    @BeforeEach
    void clean() { incidents.reset(); }

    AgentLane lane(IncidentView v, AgentKind k) { return v.agents().stream().filter(a -> a.agent() == k).findFirst().orElseThrow(); }

    @Test
    void 골절_첫_칸에_가까운_119안전센터() {
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "넘어지셨어요", null).incidentId();
        incidents.await(id);
        assertThat(lane(incidents.view(id), AgentKind.CARE).findings())
                .anyMatch(f -> f.text().startsWith("가장 가까운 119안전센터 · ") && f.source().label().contains("119안전센터"));
    }

    @Test
    void 고립_예방에_한파쉼터_겨울에만_그리고_119칸에_가까운_센터() {
        long id = incidents.open(1, 101, IncidentType.ISOLATION, "전화를 안 받으세요", null).incidentId();
        incidents.await(id);
        IncidentView v = incidents.view(id);
        assertThat(v.first().items().get(3).detail()).contains("119안전센터"); // 0단계(다른 생존 신호) 다음 1·2·3단계
        int m = LocalDate.now().getMonthValue();
        boolean winter = m == 12 || m <= 2;
        assertThat(lane(v, AgentKind.PREVENT).findings().stream().anyMatch(f -> f.text().startsWith("한파쉼터 · "))).isEqualTo(winter);
    }
}
