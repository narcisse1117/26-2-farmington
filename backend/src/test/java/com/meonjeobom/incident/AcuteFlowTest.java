package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.data.Profiles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** 급성통증: 행정이 산정특례를 먼저 찾고, 비용이 그걸로 급여 본인부담을 5%로 계산한다. 퇴원 뒤엔 결정 카드 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class AcuteFlowTest {
    @Autowired IncidentService incidents;
    @Autowired Profiles profiles;

    @BeforeEach
    void clean() { incidents.reset(); }

    @Test
    void 산정특례를_먼저_찾고_비용에_반영한다() {
        long id = incidents.open(1, 101, IncidentType.ACUTE, "가슴이 아프다고 하세요", null).incidentId();
        incidents.await(id);
        IncidentView v = incidents.view(id);
        AgentLane admin = v.agents().stream().filter(a -> a.agent() == AgentKind.ADMIN).findFirst().orElseThrow();
        assertThat(admin.findings()).anyMatch(f -> f.text().startsWith("중증질환 산정특례"));

        // 시술·입원 2,400,000 → 산정특례 600,000 (20% → 5%). 보험·실부담은 코드 계산
        Facts f = v.money().facts();
        assertThat(f.items().get(0).item()).isEqualTo("시술·입원 (산정특례)");
        assertThat(f.items().get(0).total()).isEqualTo(600_000);
        assertThat(f.estimate()).isEqualTo(2_100_000);
        assertThat(f.insuranceTotal()).isEqualTo(1_050_000);
        assertThat(f.net()).isEqualTo(1_050_000);
        AgentLane cost = v.agents().stream().filter(a -> a.agent() == AgentKind.COST).findFirst().orElseThrow();
        assertThat(cost.findings()).anyMatch(x -> x.text().contains("약 36만원 줄어요"));

        // 실행 순서: 행정이 끝난 뒤에 비용이 시작
        Incident inc = incidentOf(id);
        var admin1 = inc.stepLog.stream().filter(s -> s.stepId().equals("admin")).findFirst().orElseThrow();
        var cost1 = inc.stepLog.stream().filter(s -> s.stepId().equals("cost")).findFirst().orElseThrow();
        assertThat(cost1.start()).isAfterOrEqualTo(admin1.end());

        // 퇴원 통보 → 결정 카드
        incidents.discharge(id, 101, LocalDate.now().plusDays(5));
        incidents.await(id);
        v = incidents.view(id);
        assertThat(v.decisions()).hasSize(1);
        assertThat(v.decisions().get(0).options()).extracting(Option::title).containsExactly("요양병원 재활 4주", "집 + 외래 재활");
    }


    Incident incidentOf(long id) {
        try {
            var f = IncidentService.class.getDeclaredField("incidents");
            f.setAccessible(true);
            return ((java.util.Map<Long, Incident>) f.get(incidents)).get(id);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
}
