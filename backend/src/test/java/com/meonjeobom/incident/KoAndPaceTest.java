package com.meonjeobom.incident;

import com.meonjeobom.incident.Model.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 화면 문장(조사·병원 이름)과 시연 속도(단계가 차례로 켜짐), 관제에 가족 이야기를 안 보냄 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class KoAndPaceTest {
    @Autowired IncidentService incidents;

    @Test
    void 받침_보고_으로_로를_고른다() {
        assertThat(Ko.ro("국립중앙의료원")).isEqualTo("국립중앙의료원으로");
        assertThat(Ko.ro("외상골절")).isEqualTo("외상골절로");
        assertThat(Ko.ro("급성통증")).isEqualTo("급성통증으로");
        assertThat(Ko.ro("집 + 외래 재활")).isEqualTo("집 + 외래 재활로");
        assertThat(Ko.ro("방문요양")).isEqualTo("방문요양으로");
        assertThat(Ko.ro("서울대학교병원")).isEqualTo("서울대학교병원으로");
        assertThat(Ko.ro("베스티안서울병원")).isEqualTo("베스티안서울병원으로");
    }

    @Test
    void 법인_이름을_떼고_병원_이름만() {
        assertThat(Ko.shortName("재단법인베스티안재단베스티안서울병원")).isEqualTo("베스티안서울병원");
        assertThat(Ko.shortName("국립중앙의료원")).isEqualTo("국립중앙의료원");
        assertThat(Ko.shortName("순천향대학교부속서울병원")).isEqualTo("순천향대학교부속서울병원");
    }

    @Test
    void 화면_기록에_자리표시_조사가_없다() {
        incidents.reset();
        long id = incidents.open(1, 101, null, "집에서 미끄러져 넘어지셨어요", null).incidentId();
        incidents.await(id);
        incidents.changeType(id, 101, IncidentType.ACUTE);
        incidents.await(id);
        var v = incidents.view(id);
        incidents.chooseFirst(id, 101, v.first().items().get(0).name());
        v = incidents.view(id);
        assertThat(v.timeline()).noneMatch(t -> t.text().contains("(으)로"));
        assertThat(v.orchestrator().events()).noneMatch(e -> e.contains("(으)로"));
        assertThat(v.first().items()).noneMatch(i -> i.name().startsWith("재단법인"));
    }

    @Test
    void 시연_속도면_에이전트가_진행_중으로_보인다() throws Exception {
        incidents.reset();
        incidents.stepDelay(400);
        try {
            long id = incidents.open(1, 101, IncidentType.FRACTURE, "넘어지셨어요", null).incidentId();
            boolean sawRunning = false;
            for (int i = 0; i < 40 && !sawRunning; i++) {
                sawRunning = incidents.view(id).agents().stream().anyMatch(a -> a.state() == RunState.RUNNING);
                Thread.sleep(50);
            }
            assertThat(sawRunning).isTrue();
            incidents.await(id);
        } finally {
            incidents.stepDelayReset();
        }
    }

    @Test
    void 관제에는_투표_분담_몸_상태_이야기를_보내지_않는다() {
        assertThat(IncidentService.familyPrivate("B안에 투표 (집 + 간병인 2주 + 방문요양)")).isTrue();
        assertThat(IncidentService.familyPrivate("분담안을 요청했어요 (간병 반영)")).isTrue();
        assertThat(IncidentService.familyPrivate("간병 2일을 기록했어요")).isTrue();
        assertThat(IncidentService.familyPrivate("혈압약 드시는데 목소리가 평소와 달라요")).isTrue();
        assertThat(IncidentService.familyPrivate("'병원 가서 입원 수속' 제가 할게요")).isFalse();
    }
}
