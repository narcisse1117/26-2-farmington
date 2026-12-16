package com.meonjeobom.incident;

import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 실종: 찾은 뒤 예방 에이전트가 지문 사전등록·배회감지기·검진을 정리하고, 중재가 마감으로 나눈다 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class MissingFoundTest {
    @Autowired IncidentService incidents;

    @BeforeEach
    void clean() { incidents.reset(); }

    @Test
    void 찾은_뒤_예방과_마감() {
        long id = incidents.open(1, 102, IncidentType.MISSING, "집에 안 계세요", null).incidentId();
        incidents.await(id);
        assertThat(incidents.view(id).deadlines()).isEmpty();

        incidents.found(id, 101, false);
        incidents.await(id);
        IncidentView v = incidents.view(id);
        AgentLane prevent = v.agents().stream().filter(a -> a.agent() == AgentKind.PREVENT).findFirst().orElseThrow();
        assertThat(prevent.state()).isEqualTo(RunState.DONE);
        assertThat(prevent.findings()).anyMatch(f -> f.text().startsWith("지문 등 사전등록"))
                .anyMatch(f -> f.text().startsWith("배회감지기"));
        assertThat(v.deadlines()).extracting(Deadline::title)
                .anyMatch(t -> t.startsWith("지문 등 사전등록 · ")).anyMatch(t -> t.startsWith("배회감지기 신청 문의"));
        assertThat(v.deadlines()).allMatch(d -> d.owner() != null);
        assertThatThrownBy(() -> incidents.found(id, 102, false)).isInstanceOf(CareException.class);
    }
}
