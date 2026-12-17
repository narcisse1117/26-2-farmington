package com.meonjeobom.incident;

import com.meonjeobom.care.CareService;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.recovery.RecoveryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 계획서 '자발적 제어 및 피드백 루프': 한 에이전트가 낸 결과(이벤트)로 다른 에이전트들이 사람 없이 다시 움직인다.
 * 판정은 그대로 코드 규칙이고, 바뀐 이유는 종합 에이전트 기록(events)과 생각 흐름(trace)에 남는다.
 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class AgentEventsTest {
    @Autowired IncidentService incidents;
    @Autowired RecoveryService recovery;
    @Autowired CareService care;
    @Autowired CallWatchAgent watch;

    @BeforeEach
    void clean() { incidents.reset(); care.reset(); }

    static AgentLane lane(IncidentView v, AgentKind k) { return v.agents().stream().filter(a -> a.agent() == k).findFirst().orElseThrow(); }

    @Test
    void 찾았는데_다치셨으면_종류를_바꾸지_않아도_치료_비용_행정이_다시_돈다() {
        long id = incidents.open(1, 102, IncidentType.MISSING, "집에 안 계세요", null).incidentId();
        incidents.await(id);
        assertThat(lane(incidents.view(id), AgentKind.COST).state()).isEqualTo(RunState.SKIPPED);

        incidents.found(id, 101, true);
        incidents.await(id);
        IncidentView v = incidents.view(id);
        assertThat(v.type()).isEqualTo("MISSING");
        assertThat(lane(v, AgentKind.CARE).state()).isEqualTo(RunState.DONE);
        assertThat(lane(v, AgentKind.COST).state()).isEqualTo(RunState.DONE);
        assertThat(v.money()).isNotNull();
        assertThat(lane(v, AgentKind.ADMIN).findings()).anyMatch(f -> f.text().startsWith("① 간호·간병통합서비스 병동"));
        assertThat(v.first().title()).isNotBlank();
        assertThat(v.first().items()).anyMatch(i -> i.detail() != null && i.detail().contains("응급실"));
        assertThat(v.roles()).extracting(RoleCard::title).contains("병원 가서 입원 수속");
        assertThat(v.orchestrator().events()).anyMatch(e -> e.contains("중재 에이전트: 찾았는데 다치셨어요") && e.contains("사람 없이 다시 부름"));
        assertThat(v.trace()).anyMatch(t -> t.who().equals("중재 에이전트") && t.kind().equals("HANDOFF"));
    }

    @Test
    void 아파요가_2일_이어지면_예방이_알리고_치료회복과_중재가_다시_움직인다() {
        long id = incidents.open(1, 101, IncidentType.ACUTE, "가슴이 아프다고 하세요", null).incidentId();
        incidents.await(id);
        recovery.record(1, LocalDate.now().minusDays(1), "FEEL", "아파요", true);
        recovery.record(1, "FEEL", "아파요", true);
        incidents.await(id);
        IncidentView v = incidents.view(id);
        assertThat(lane(v, AgentKind.CARE).findings()).anyMatch(f -> f.text().startsWith("'아파요'가 2일 이어졌어요"));
        assertThat(v.roles()).extracting(RoleCard::title).contains("외래 진료 앞당겨 모시고 가기");
        assertThat(v.orchestrator().events()).anyMatch(e -> e.contains("예방 에이전트: '아파요'가 2일 이어졌어요"));
    }

    @Test
    void 심리고립_중에_응급_신호를_들으면_예방이_급성통증으로_다시_짠다() {
        care.callResult(1, false, null, null, null);
        IncidentView iso = incidents.all().stream().filter(x -> x.seniorId() == 1).findFirst().orElseThrow();
        assertThat(iso.type()).isEqualTo("ISOLATION");
        incidents.await(iso.incidentId());

        watch.hear(1, "갑자기 말이 어눌해지고 오른쪽 팔다리에 힘이 하나도 없어");
        incidents.await(iso.incidentId());
        IncidentView v = incidents.view(iso.incidentId());
        assertThat(v.incidentId()).isEqualTo(iso.incidentId());
        assertThat(v.type()).isEqualTo("ACUTE");
        assertThat(v.warning()).isNotNull();
        assertThat(v.first().items()).anyMatch(i -> i.detail() != null && i.detail().contains("응급실"));
        // 앞의 기록을 잃지 않는다
        assertThat(v.timeline()).anyMatch(t -> t.text().contains("심리고립 사고 대응을 열었어요"));
        assertThat(v.timeline()).anyMatch(t -> t.text().contains("심리고립 대응을 급성통증으로 바꿨어요"));
        assertThat(v.orchestrator().events()).anyMatch(e -> e.startsWith(e.substring(0, 6)) && e.contains("예방 에이전트:") && e.contains("사람 없이 다시 짬"));
    }
}
