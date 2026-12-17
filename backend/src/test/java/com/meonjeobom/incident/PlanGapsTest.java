package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 계획서 할 일 7(입원 준비물) · 8(회사 업무 공백) · 20(퇴원환자 단기집중서비스) · 인지장애 대처(치매상담콜센터·섬망) */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class PlanGapsTest {
    @Autowired IncidentService incidents;

    @BeforeEach
    void clean() { incidents.reset(); }

    static List<Finding> lane(IncidentView v, AgentKind k) {
        return v.agents().stream().filter(a -> a.agent() == k).findFirst().orElseThrow().findings();
    }

    @Test
    void 입원하면_준비물과_가족돌봄휴가를_안내한다() {
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "넘어지셨어요", null).incidentId();
        incidents.await(id);
        IncidentView v = incidents.view(id);
        assertThat(lane(v, AgentKind.ADMIN)).anyMatch(f -> f.text().startsWith("입원 준비물") && f.text().contains("약 봉투"));
        assertThat(lane(v, AgentKind.MEDIATOR)).anyMatch(f -> f.text().contains("가족돌봄휴가 연 10일") && f.text().contains("90일")
                && f.source().label().contains("제22조의2"));
        // 지원 제도 개수에는 준비물 안내를 세지 않는다
        assertThat(v.agents().stream().filter(a -> a.agent() == AgentKind.ADMIN).findFirst().orElseThrow().headline()).doesNotContain("준비물");
    }

    @Test
    void 퇴원하면_14일_안에_주민센터_단기집중서비스_마감() {
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "넘어지셨어요", null).incidentId();
        incidents.await(id);
        LocalDate out = LocalDate.now().plusDays(10);
        incidents.discharge(id, 101, out);
        incidents.await(id);
        Deadline d = incidents.view(id).deadlines().stream().filter(x -> x.title().startsWith("퇴원환자 단기집중서비스")).findFirst().orElseThrow();
        assertThat(d.title()).contains("주민센터");
        assertThat(d.due()).isEqualTo(out.plusDays(14));
        assertThat(d.source().label()).contains("노인맞춤돌봄");
    }

    @Test
    void 인지장애는_치매상담콜센터와_섬망_응급_안내() {
        long id = incidents.open(1, 101, IncidentType.COGNITIVE, "같은 말을 반복하세요", null).incidentId();
        incidents.await(id);
        IncidentView v = incidents.view(id);
        List<Finding> all = v.agents().stream().flatMap(a -> a.findings().stream()).toList();
        assertThat(all).anyMatch(f -> f.text().contains("1899-9988"));
        assertThat(all).anyMatch(f -> f.text().contains("섬망") && f.text().contains("119"));
    }
}
