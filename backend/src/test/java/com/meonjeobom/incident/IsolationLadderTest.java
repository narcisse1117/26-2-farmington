package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.FirstItem;
import com.meonjeobom.incident.Model.IncidentType;
import com.meonjeobom.care.CareException;
import com.meonjeobom.care.CareService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 심리고립: 연락 사다리가 자녀 → 주민센터 → 119 로 올라가고, '연락됐어요'로 멈춘다 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class IsolationLadderTest {
    @Autowired IncidentService incidents;
    @Autowired CareService care;

    @BeforeEach
    void clean() { incidents.reset(); }

    long open() {
        long id = incidents.open(1, 101, IncidentType.ISOLATION, "사흘째 전화를 안 받으세요", null).incidentId();
        incidents.await(id);
        return id;
    }

    @Test
    void 단계가_올라가고_연락되면_멈춘다() {
        long id = open();
        IncidentView v = incidents.view(id);
        assertThat(v.first().items()).extracting(FirstItem::state).containsExactly("DONE", "NOW", "NEXT", "NEXT");
        assertThat(v.first().items().get(2).name()).matches("2단계 · 주민센터 확인 요청 · .*(주민센터|행정복지센터)");
        assertThat(v.agents()).anyMatch(a -> a.findings().stream().anyMatch(f -> f.text().startsWith("정신건강 기관")));

        v = incidents.nextLadderStep(id);
        assertThat(v.first().items()).extracting(FirstItem::state).containsExactly("DONE", "DONE", "NOW", "NEXT");
        assertThat(v.timeline()).anyMatch(t -> t.text().startsWith("자녀 모두 연락이 닿지 않아 2단계로"));

        v = incidents.reached(id, 102);
        assertThat(v.first().chosen()).isEqualTo("연락됨");
        assertThat(v.first().items()).extracting(FirstItem::state).containsExactly("DONE", "DONE", "DONE", "SKIPPED");
        assertThat(v.first().items().get(2).detail()).isEqualTo("김민수 연락이 닿았어요");
        assertThatThrownBy(() -> incidents.nextLadderStep(id)).isInstanceOf(CareException.class);
    }

    @Test
    void 마지막은_119() {
        long id = open();
        incidents.nextLadderStep(id);
        IncidentView v = incidents.nextLadderStep(id);
        assertThat(v.first().items().get(3).state()).isEqualTo("NOW");
        assertThat(v.first().items().get(3).tel()).isEqualTo("119");
        assertThatThrownBy(() -> incidents.nextLadderStep(id)).hasMessageContaining("마지막 단계");
    }

    @Test
    void 다른_사고에는_사다리가_없다() {
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "넘어지셨어요", null).incidentId();
        incidents.await(id);
        assertThatThrownBy(() -> incidents.reached(id, 101)).isInstanceOf(CareException.class);
    }

    @Test
    void 사연5_다른_생존_신호가_있으면_무응답만으로_사고를_열지_않는다() {
        care.reset();
        care.parentOk(1);                                   // 부모님 앱 '괜찮아요' 방금
        care.callResult(1, false, null, null, null);        // 안부전화는 못 받으심
        assertThat(incidents.all()).noneMatch(v -> v.seniorId() == 1 && v.type().equals("ISOLATION"));
        assertThat(care.householdLog(1)).anyMatch(t -> t.text().startsWith("다른 생존 신호 있음 (부모님 앱"));
    }

    @Test
    void 사연5_신호가_없으면_열고_0단계에_적고_이유를_남기면_예방이_바뀐다() {
        care.reset();
        care.callResult(1, false, null, null, null);
        IncidentView v = incidents.all().stream().filter(x -> x.seniorId() == 1 && x.type().equals("ISOLATION")).findFirst().orElseThrow();
        incidents.await(v.incidentId());
        v = incidents.view(v.incidentId());
        assertThat(v.orchestrator().trigger()).contains("다른 생존 신호 없음");
        assertThat(v.first().items().get(0).name()).startsWith("0단계 · 다른 생존 신호 확인");
        assertThat(v.first().items().get(0).detail()).contains("신호 없음");

        v = incidents.reached(v.incidentId(), 101, IncidentService.ReachCause.PHONE);
        assertThat(v.timeline()).anyMatch(t -> t.text().equals("어머님과 연락이 닿았어요 · 이유: 휴대폰 문제 (고장·배터리·무음)"));
        var prevent = v.agents().stream().filter(a -> a.agent() == Model.AgentKind.PREVENT).findFirst().orElseThrow();
        assertThat(prevent.headline()).startsWith("이번엔 휴대폰 문제").contains("보조 연락처");
    }

    @Test
    void 모의_위기정보는_예방_에이전트_감지에_모의라고_붙는다() {
        care.reset();
        care.demoCrisis(1, java.util.List.of("단전", "건강보험료 3개월 체납"));
        assertThat(care.household(1).crisis()).containsExactly("단전 (모의)", "건강보험료 3개월 체납 (모의)");
        assertThat(care.household(1).risk().reasons()).anyMatch(r -> r.startsWith("위기정보 단전 (모의)"));
        care.callResult(1, false, null, null, null);
        IncidentView v = incidents.all().stream().filter(x -> x.seniorId() == 1 && x.type().equals("ISOLATION")).findFirst().orElseThrow();
        incidents.await(v.incidentId());
        v = incidents.view(v.incidentId());
        var prevent = v.agents().stream().filter(a -> a.agent() == Model.AgentKind.PREVENT).findFirst().orElseThrow();
        assertThat(prevent.findings()).anyMatch(f -> f.text().startsWith("위기정보 2종 · 단전 (모의)") && f.source().label().contains("모의"));
        assertThat(care.householdLog(1)).anyMatch(t -> t.text().contains("+ 위기정보 단전 (모의)"));
        care.demoCrisis(1, java.util.List.of());
        assertThat(care.household(1).crisis()).isEmpty();
    }
}
