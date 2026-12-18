package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.push.Notifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** 계획서 표 8 ② 중재: 형제간 응급 상황 실시간 브리핑으로 정보 소외 및 비난 방지 — 같은 브리핑을 형제 모두에게 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class FamilyBriefTest {
    @Autowired IncidentService incidents;
    @Autowired Notifier notifier;

    @BeforeEach
    void clean() { incidents.reset(); }

    static AgentLane lane(IncidentView v, AgentKind k) { return v.agents().stream().filter(a -> a.agent() == k).findFirst().orElseThrow(); }

    @Test
    void 병원이_정해지면_형제_모두에게_같은_브리핑이_간다() {
        long id = incidents.open(1, 101, IncidentType.ACUTE, "머리가 아프다고 하세요", null).incidentId();
        incidents.await(id);
        String er = incidents.view(id).first().items().get(0).name();
        incidents.chooseFirst(id, 101, er);
        incidents.await(id);
        IncidentView v = incidents.view(id);
        assertThat(v.timeline()).anyMatch(t -> t.who().equals("MEDIATOR") && t.text().startsWith("형제 브리핑 2 · ") && t.text().contains(er + "에서 진료 중"));
        assertThat(lane(v, AgentKind.MEDIATOR).findings()).anyMatch(f -> f.text().startsWith("브리핑 · 형제 3명에게 같은 내용"));
        assertThat(notifier.recent()).anySatisfy(s -> {
            assertThat(s.push().body()).startsWith("형제 브리핑");
            assertThat(s.to()).hasSize(3);
        });
    }

    @Test
    void 퇴원_날짜가_정해지면_다음_브리핑에_퇴원과_결정할_일이_들어간다() {
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "넘어지셨어요", null).incidentId();
        incidents.await(id);
        incidents.chooseFirst(id, 101, incidents.view(id).first().items().get(0).name());
        incidents.await(id);
        incidents.discharge(id, 101, LocalDate.now().plusDays(5));
        incidents.await(id);
        IncidentView v = incidents.view(id);
        assertThat(v.timeline()).anyMatch(t -> t.who().equals("MEDIATOR") && t.text().startsWith("형제 브리핑 3 · ") && t.text().contains("퇴원 예정") && t.text().contains("투표 · "));
        // 아직 아무도 투표하지 않았으면 0명 (가족 수가 아니라 실제 표만 센다)
        assertThat(v.timeline()).anyMatch(t -> t.who().equals("MEDIATOR") && t.text().startsWith("형제 브리핑 3 · ") && t.text().contains("(0/3명)"));
    }
}
