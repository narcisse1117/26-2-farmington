package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.IncidentType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 종합 에이전트(오케스트레이터)가 화면에 보인다: 무엇으로 사고 종류를 정했는지, 어떤 순서로 누구를 불렀는지,
 * 누구의 결과가 누구에게 넘어갔는지, 상황이 바뀌어 다시 짠 기록.
 */
@SpringBootTest(properties = {"care.auto-call=false"})
class OrchestratorTest {
    @Autowired IncidentService incidents;

    @BeforeEach
    void reset() { incidents.reset(); }

    @Test
    void 도와주세요로_열리면_왜_그_순서인지_보인다() {
        incidents.openFromSos(1);
        long id = incidents.openOf(1).orElseThrow().id;
        incidents.await(id);
        var o = incidents.view(id).orchestrator();
        assertThat(o.trigger()).contains("도와주세요").contains("급성통증");
        assertThat(o.playbook()).isEqualTo("급성통증");
        // 단계: 처음 열 때 5개는 끝, 퇴원 뒤 4개는 기다림
        assertThat(o.steps()).filteredOn(s -> s.when().equals("OPEN")).allMatch(s -> s.state().equals("DONE"));
        assertThat(o.steps()).filteredOn(s -> s.when().equals("DISCHARGE")).allMatch(s -> s.state().equals("WAITING"));
        // 넘겨주기: 행정 → 비용 (산정특례를 찾아야 비용을 제대로 셈)
        assertThat(o.handoffs()).anySatisfy(h -> {
            assertThat(h.from()).isEqualTo("ADMIN");
            assertThat(h.to()).isEqualTo("COST");
            assertThat(h.what()).isNotBlank();
        });
        assertThat(o.headline()).contains("퇴원");
        assertThat(o.events()).isNotEmpty();
    }

    @Test
    void 상황이_바뀌면_다시_짜고_기록한다() {
        long id = incidents.open(1, 101, null, "화장실에서 넘어지셨어요", null).incidentId();
        incidents.await(id);
        IncidentView v = incidents.view(id);
        assertThat(v.orchestrator().trigger()).contains("메모").contains("외상골절");
        incidents.discharge(id, 101, LocalDate.now().plusDays(4));
        incidents.await(id);
        v = incidents.view(id);
        assertThat(v.orchestrator().events()).anyMatch(e -> e.contains("퇴원"));
        assertThat(v.orchestrator().steps()).filteredOn(s -> !s.when().equals("PAIN")) // '아파요' 단계는 예방 에이전트가 PAIN 을 낼 때만
                .allMatch(s -> s.state().equals("DONE") || s.state().equals("SKIPPED"));
        incidents.changeType(id, 101, IncidentType.ACUTE);
        incidents.await(id);
        assertThat(incidents.view(id).orchestrator().events()).anyMatch(e -> e.contains("종류") && e.contains("급성통증"));
        // 관제 화면에도 같은 종합 줄
        assertThat(incidents.allForOps().get(0).orchestrator()).isNotNull();
    }
}
