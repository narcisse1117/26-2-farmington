package com.meonjeobom.care;

import com.meonjeobom.event.SseHub;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.*;

/** 앱 버튼 순서대로 상태가 바뀌는지 (서버만, 스프링 없이) */
class CareFlowTest {
    CareService care;

    @BeforeEach
    void setUp() { care = new CareService(new SseHub()); }

    @Test
    void 무응답_가족모두못함_당번확인() {
        care.callResult(1, false, null, null, null);
        var c = care.openCaseOf(1).orElseThrow();
        assertThat(c.stage()).isEqualTo("FAMILY");
        assertThat(c.family()).hasSize(2).allMatch(f -> f.answer().equals("NOTIFIED"));
        assertThat(care.parentStatus(1).status()).isEqualTo("확인 필요");

        care.familyAnswer(c.id(), 101, FamilyAnswer.TRYING);
        assertThatThrownBy(() -> care.familyAnswer(c.id(), 102, FamilyAnswer.TRYING))
                .hasMessageContaining("김민지 님이 이미 확인 중");
        care.familyAnswer(c.id(), 101, FamilyAnswer.NOT_REACHED);
        assertThat(care.caseView(c.id()).stage()).isEqualTo("FAMILY");
        care.familyAnswer(c.id(), 102, FamilyAnswer.CANT);
        assertThat(care.caseView(c.id()).stage()).isEqualTo("HELPER_REQUESTED");
        assertThat(care.helperRequests(201)).hasSize(1);

        care.helperAccept(c.id(), 201);
        care.helperArrive(c.id(), 201);
        var done = care.helperResult(c.id(), 201, "OK");
        assertThat(done.stage()).isEqualTo("CLOSED");
        assertThat(done.result()).isEqualTo("HELPER_OK");
        assertThat(care.parentStatus(1).status()).isEqualTo("평소와 같음");
        assertThat(care.helperRequests(201)).isEmpty();
    }

    @Test
    void 통화중_넘어졌다_규칙으로_119() {
        care.callResult(2, true, "아까 화장실에서 넘어졌는데 허리가 아파", "허리 통증", List.of());
        var c = care.openCaseOf(2).orElseThrow();
        assertThat(c.kind()).isEqualTo("ACCIDENT");
        assertThat(c.stage()).isEqualTo("EMERGENCY");
        assertThat(care.parentStatus(2).state()).isEqualTo("EMERGENCY");
        // 부모님 '괜찮아요'로 119 건이 닫히지 않음
        care.parentOk(2);
        assertThat(care.openCaseOf(2)).isPresent();
        care.opsClose(c.id(), "119 이송 확인");
        assertThat(care.openCaseOf(2)).isEmpty();
    }

    @Test
    void 이상신호는_살펴볼점_확인건없음() {
        care.callResult(3, true, "요즘 입맛이 없어", "식사를 거르심", List.of("식사 거름"));
        assertThat(care.parentStatus(3).status()).isEqualTo("살펴볼 점");
        assertThat(care.openCaseOf(3)).isEmpty();
    }

    @Test
    void 무응답뒤_부모님_괜찮아요면_끝() {
        care.callResult(4, false, null, null, null);
        care.parentOk(4);
        assertThat(care.openCaseOf(4)).isEmpty();
        assertThat(care.parentStatus(4).status()).isEqualTo("평소와 같음");
    }

    @Test
    void 도와주세요_그리고_당번_도움필요() {
        care.parentSos(5);
        var c = care.openCaseOf(5).orElseThrow();
        assertThat(c.kind()).isEqualTo("SOS");
        assertThat(care.helperRequests(205)).hasSize(1);
        assertThatThrownBy(() -> care.familyAnswer(c.id(), 108, FamilyAnswer.REACHED)).isInstanceOf(CareException.class);
    }

    @Test
    void 당번이_못가면_관제확인() {
        care.callResult(4, false, null, null, null);
        var c = care.openCaseOf(4).orElseThrow();
        care.familyAnswer(c.id(), 107, FamilyAnswer.CANT);
        var v = care.helperDecline(c.id(), 204);
        assertThat(v.helperDeclined()).isTrue();
        assertThat(v.stage()).isEqualTo("HELPER_REQUESTED");
    }
}
