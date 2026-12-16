package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.FirstItem;
import com.meonjeobom.incident.Model.IncidentType;
import com.meonjeobom.care.CareException;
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
        assertThat(v.first().items()).extracting(FirstItem::state).containsExactly("NOW", "NEXT", "NEXT");
        assertThat(v.first().items().get(1).name()).matches("2단계 · 주민센터 확인 요청 · .*(주민센터|행정복지센터)");
        assertThat(v.agents()).anyMatch(a -> a.findings().stream().anyMatch(f -> f.text().startsWith("정신건강 기관")));

        v = incidents.nextLadderStep(id);
        assertThat(v.first().items()).extracting(FirstItem::state).containsExactly("DONE", "NOW", "NEXT");
        assertThat(v.timeline()).anyMatch(t -> t.text().startsWith("자녀 모두 연락이 닿지 않아 2단계로"));

        v = incidents.reached(id, 102);
        assertThat(v.first().chosen()).isEqualTo("연락됨");
        assertThat(v.first().items()).extracting(FirstItem::state).containsExactly("DONE", "DONE", "SKIPPED");
        assertThat(v.first().items().get(1).detail()).isEqualTo("김민수 연락이 닿았어요");
        assertThatThrownBy(() -> incidents.nextLadderStep(id)).isInstanceOf(CareException.class);
    }

    @Test
    void 마지막은_119() {
        long id = open();
        incidents.nextLadderStep(id);
        IncidentView v = incidents.nextLadderStep(id);
        assertThat(v.first().items().get(2).state()).isEqualTo("NOW");
        assertThat(v.first().items().get(2).tel()).isEqualTo("119");
        assertThatThrownBy(() -> incidents.nextLadderStep(id)).hasMessageContaining("마지막 단계");
    }

    @Test
    void 다른_사고에는_사다리가_없다() {
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "넘어지셨어요", null).incidentId();
        incidents.await(id);
        assertThatThrownBy(() -> incidents.reached(id, 101)).isInstanceOf(CareException.class);
    }
}
