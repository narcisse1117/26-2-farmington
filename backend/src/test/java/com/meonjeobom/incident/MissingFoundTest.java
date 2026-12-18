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
        // 시연 가구는 지문 사전등록이 돼 있음 → 예방은 '돼 있어요'만, 마감에는 안 나옴
        assertThat(prevent.findings()).anyMatch(f -> f.text().startsWith("지문 등 사전등록은 돼 있어요"))
                .anyMatch(f -> f.text().startsWith("배회감지기"))
                .anyMatch(f -> f.text().startsWith("2025년 한 해 치매 어르신 53,644명이 사전등록을 했어요 (2012년 2,127명)"));
        assertThat(v.deadlines()).extracting(Deadline::title)
                .noneMatch(t -> t.startsWith("지문 등 사전등록")).anyMatch(t -> t.startsWith("배회감지기 신청 문의"));
        assertThat(v.deadlines()).allMatch(d -> d.owner() != null);
        assertThatThrownBy(() -> incidents.found(id, 102, false)).isInstanceOf(CareException.class);
    }

    @Test
    void 사연4_첫_칸에_마지막_위치_가족만_그리고_경찰_진행을_모두에게() {
        long id = incidents.open(1, 102, IncidentType.MISSING, "집에 안 계세요", null).incidentId();
        incidents.await(id);
        IncidentView v = incidents.view(id);
        assertThat(v.first().items().get(0).name()).startsWith("마지막 위치 · ");
        assertThat(v.first().items().get(0).lat()).isNotNull();
        IncidentView ops = incidents.allForOps().stream().filter(o -> o.incidentId() == id).findFirst().orElseThrow();
        assertThat(ops.first().items()).noneMatch(i -> i.name().startsWith("마지막 위치"));

        v = incidents.policeUpdate(id, 101, "중부경찰서에서 CCTV 확인 중이래요");
        assertThat(v.timeline()).anyMatch(t -> t.text().equals("경찰 진행: 중부경찰서에서 CCTV 확인 중이래요"));
        ops = incidents.allForOps().stream().filter(o -> o.incidentId() == id).findFirst().orElseThrow();
        assertThat(ops.timeline()).noneMatch(t -> t.text().contains("CCTV"));
        assertThatThrownBy(() -> incidents.policeUpdate(id, 101, " ")).isInstanceOf(CareException.class);
    }
}
