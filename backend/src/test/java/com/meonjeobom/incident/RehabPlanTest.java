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

/**
 * 퇴원 뒤 재활 연결 (계획서 할 일 21 · 회복 관리 화면의 연계 기관):
 * 치료·회복 에이전트가 복지부 지정 회복기 재활의료기관과 집 근처 재택의료·방문간호를 공공데이터에서 찾고,
 * 가족이 퇴원 뒤 장소를 고르면 그에 맞는 재활 일정을 짠다. 관제에는 기관만 보이고 가족이 고른 내용은 안 보인다.
 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class RehabPlanTest {
    @Autowired IncidentService incidents;

    @BeforeEach
    void clean() { incidents.reset(); }

    long dischargedAcute() {
        long id = incidents.open(1, 101, IncidentType.ACUTE, "머리가 아프고 토하셨대요", null).incidentId();
        incidents.await(id);
        incidents.discharge(id, 101, LocalDate.now().plusDays(10));
        incidents.await(id);
        return id;
    }

    void voteAll(long id, String option) {
        IncidentView v = incidents.view(id);
        long dec = v.decisions().get(0).decisionId();
        for (Guardian g : v.family()) {
            if (g == null) continue;
            if ("DECIDED".equals(incidents.view(id).decisions().get(0).state())) break;
            incidents.vote(id, dec, g.id(), option);
        }
    }

    @Test
    void 퇴원하면_재활_기관을_공공데이터에서_찾는다() {
        long id = dischargedAcute();
        Rehab r = incidents.view(id).rehab();
        assertThat(r).isNotNull();
        assertThat(r.places()).filteredOn(p -> p.detail().contains("회복기 재활의료기관")).hasSizeGreaterThanOrEqualTo(2)
                .allMatch(p -> p.lat() != null && p.source().label().contains("재활의료기관 지정"));
        assertThat(r.places()).anyMatch(p -> p.detail().contains("방문간호") || p.detail().contains("재택의료") || p.detail().contains("가정간호"));
        assertThat(r.chosen()).isNull();
        assertThat(r.roadmap()).anyMatch(s -> s.contains("가족이 고르면"));
    }

    @Test
    void 집으로_정하면_외래_재활_일정() {
        long id = dischargedAcute();
        voteAll(id, "B");
        IncidentView v = incidents.view(id);
        Rehab r = v.rehab();
        assertThat(r.chosen()).isEqualTo("집 + 외래 재활");
        String nearestRehab = r.places().stream().filter(p -> p.detail().contains("회복기")).findFirst().orElseThrow().name();
        assertThat(r.roadmap()).anyMatch(s -> s.contains("외래") && s.contains(nearestRehab));
        assertThat(r.roadmap()).anyMatch(s -> s.contains("통합돌봄"));
        assertThat(v.timeline()).anyMatch(t -> t.who().equals("CARE") && t.text().startsWith("재활 일정을 짰어요"));
    }

    @Test
    void 입원_재활로_정하면_재활병원_입원_일정() {
        long id = dischargedAcute();
        voteAll(id, "A");
        Rehab r = incidents.view(id).rehab();
        assertThat(r.roadmap().get(0)).contains("입원 재활").contains("회복기 재활의료기관");
    }

    @Test
    void 관제에는_기관만_보이고_가족이_고른_일정은_안_보인다() {
        long id = dischargedAcute();
        voteAll(id, "B");
        IncidentView ops = incidents.allForOps().stream().filter(i -> i.incidentId() == id).findFirst().orElseThrow();
        assertThat(ops.rehab().places()).isNotEmpty();
        assertThat(ops.rehab().chosen()).isNull();
        assertThat(ops.rehab().roadmap()).isEmpty();
    }
}
