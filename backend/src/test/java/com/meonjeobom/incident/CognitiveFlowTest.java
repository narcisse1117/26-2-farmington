package com.meonjeobom.incident;

import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 인지장애: 가까운 치매안심센터 → 예약 전화 → 날짜를 남기면 검진 마감·동행 담당이 잡힌다. 검사비 지원 제도 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class CognitiveFlowTest {
    @Autowired IncidentService incidents;

    @BeforeEach
    void clean() { incidents.reset(); }

    @Test
    void 센터를_고르고_예약하면_마감이_생긴다() {
        long id = incidents.open(1, 101, IncidentType.COGNITIVE, "같은 말을 반복하세요", null).incidentId();
        incidents.await(id);
        IncidentView v = incidents.view(id);
        assertThat(v.first().items()).isNotEmpty();
        assertThat(v.agents()).anyMatch(a -> a.agent() == AgentKind.ADMIN
                && a.findings().stream().anyMatch(f -> f.text().startsWith("치매 선별검사 무료"))
                && a.findings().stream().anyMatch(f -> f.text().startsWith("치매치료관리비")));
        assertThat(v.deadlines()).extracting(Deadline::title).contains("검진 예약 전화", "장기요양 등급 신청 (진단이 나오면)");
        assertThatThrownBy(() -> incidents.booked(id, 101, LocalDate.now().plusDays(3))).hasMessageContaining("먼저 치매안심센터");

        String center = v.first().items().get(0).name();
        v = incidents.chooseFirst(id, 102, center);
        assertThat(v.deadlines().get(0).title()).isEqualTo("검진 예약 전화 · " + center);
        assertThat(v.deadlines().get(0).owner()).isEqualTo(102L);

        LocalDate day = LocalDate.now().plusDays(3);
        v = incidents.booked(id, 102, day);
        assertThat(v.deadlines().get(0).done()).isTrue();
        Deadline visit = v.deadlines().get(1);
        assertThat(visit.title()).isEqualTo("치매 선별검사 모시고 가기 · " + center);
        assertThat(visit.due()).isEqualTo(day);
        assertThat(v.timeline()).anyMatch(t -> t.text().contains("선별검사 " + day.getMonthValue() + "월 " + day.getDayOfMonth() + "일로 예약"));
        assertThatThrownBy(() -> incidents.booked(id, 102, LocalDate.now().minusDays(1))).isInstanceOf(CareException.class);
    }
}
