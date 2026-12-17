package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import static org.assertj.core.api.Assertions.assertThat;

/** 계획서 표 8의 빈칸 채우기: ① 비용·중재, ④ 치료·회복, ⑤ 비용·치료·회복·중재 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class PlanCellsTest {
    @Autowired IncidentService incidents;

    @BeforeEach
    void clean() { incidents.reset(); }

    static AgentLane lane(IncidentView v, AgentKind k) { return v.agents().stream().filter(a -> a.agent() == k).findFirst().orElseThrow(); }

    @Test
    void 인지장애_비용은_검사비_치료관리비_지원을_금액으로_중재는_대처법을_형제_모두에게() {
        long id = incidents.open(1, 101, IncidentType.COGNITIVE, "같은 말을 반복하세요", null).incidentId();
        incidents.await(id);
        IncidentView v = incidents.view(id);
        AgentLane cost = lane(v, AgentKind.COST);
        assertThat(cost.state()).isEqualTo(RunState.DONE);
        assertThat(cost.findings()).anyMatch(f -> f.text().startsWith("진단·감별검사비 지원 최대 15만원") && f.source().label().contains("WLF00005004"))
                .anyMatch(f -> f.text().contains("1년이면 최대 36만원"));
        assertThat(v.timeline()).anyMatch(t -> t.who().equals("MEDIATOR") && t.text().startsWith("돌발 행동 대처 카드 4장을 형제 모두에게 보냈어요"));
        assertThat(lane(v, AgentKind.MEDIATOR).findings()).filteredOn(f -> f.text().startsWith("대처 카드 · ")).hasSize(5)
                .anyMatch(f -> f.text().startsWith("대처 카드 · 환각·의심"));
    }

    @Test
    void 심리고립_비용은_정부_지원_치료회복은_프로그램_중재는_효도_알림() {
        long id = incidents.open(1, 101, IncidentType.ISOLATION, "사흘째 전화를 안 받으세요", null).incidentId();
        incidents.await(id);
        IncidentView v = incidents.view(id);
        AgentLane cost = lane(v, AgentKind.COST);
        assertThat(cost.state()).isEqualTo(RunState.DONE);
        // 정부 지원 4가지는 복지로 출처 · 그 밖에 같은 구 동네 안부 서비스 (통합돌봄 자원)
        assertThat(cost.findings()).filteredOn(f -> !f.text().startsWith("동네 안부 서비스")).hasSize(4).allMatch(f -> f.source().label().contains("한국사회보장정보원"));
        assertThat(v.timeline()).anyMatch(t -> t.who().equals("CARE") && (t.text().contains("고립·안부·마음건강 프로그램") || t.text().contains("주민센터에서 함께")));
        assertThat(v.timeline()).anyMatch(t -> t.who().equals("MEDIATOR") && t.text().startsWith("효도 알림을 켰어요"));
        assertThat(incidents.hyodoNow()).isEqualTo(1);
        assertThat(incidents.view(id).trace()).anyMatch(t -> t.text().startsWith("효도 알림 · 오늘 당번 "));
    }

    @Test
    void 실종_찾은_뒤_마음_돌보기() {
        long id = incidents.open(1, 102, IncidentType.MISSING, "집에 안 계세요", null).incidentId();
        incidents.await(id);
        incidents.found(id, 101, false);
        incidents.await(id);
        IncidentView v = incidents.view(id);
        assertThat(lane(v, AgentKind.CARE).findings()).anyMatch(f -> f.text().startsWith("지역사회 상담 · ") && f.text().contains("정신건강복지센터"));
        assertThat(v.timeline()).anyMatch(t -> t.text().startsWith("많이 놀라셨을 수 있어요"));
    }
}
