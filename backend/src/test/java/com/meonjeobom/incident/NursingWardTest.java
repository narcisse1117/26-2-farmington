package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import static org.assertj.core.api.Assertions.assertThat;

/** 계획서 표 8 ③ 행정: 간호간병 통합 서비스 가능 병원 예약 및 간병인 긴급 수급 — 공단 운영기관 현황(서울 97곳)으로 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class NursingWardTest {
    @Autowired IncidentService incidents;

    @BeforeEach
    void clean() { incidents.reset(); }

    static AgentLane lane(IncidentView v, AgentKind k) { return v.agents().stream().filter(a -> a.agent() == k).findFirst().orElseThrow(); }

    @Test
    void 응급실_후보에_간호간병통합_병동이_있는지_같이_보여_준다() {
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "넘어지셨어요", null).incidentId();
        incidents.await(id);
        IncidentView v = incidents.view(id);
        assertThat(v.first().items()).anyMatch(i -> i.name().equals("국립중앙의료원") && i.detail().contains("간호·간병통합 병동 있음"));
        assertThat(lane(v, AgentKind.ADMIN).findings()).anyMatch(f -> f.text().startsWith("① 간호·간병통합서비스 병동 · ")
                && f.text().contains("가까운 운영 병원") && f.source().label().contains("간호간병통합서비스 운영기관 현황"));
    }

    @Test
    void 병원을_정하면_그_병원의_통합_병동_여부와_병상을_알린다() {
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "넘어지셨어요", null).incidentId();
        incidents.await(id);
        incidents.chooseFirst(id, 101, "국립중앙의료원");
        IncidentView v = incidents.view(id);
        assertThat(v.timeline()).anyMatch(t -> t.who().equals("ADMIN") && t.text().contains("국립중앙의료원은 간호·간병통합서비스 운영 병원") && t.text().contains("196병상"));
    }
}
