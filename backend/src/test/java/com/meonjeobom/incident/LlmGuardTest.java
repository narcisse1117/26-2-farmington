package com.meonjeobom.incident;

import com.meonjeobom.incident.Model.IncidentType;
import com.meonjeobom.incident.llm.Explainer;
import com.meonjeobom.incident.llm.TypeClassifier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

/** Gemini 는 설명만: 없던 숫자가 섞인 답은 버린다. 키가 없어도 종류 분류·문장은 코드로 끝까지 */
// 개발자 PC의 .env 에 실제 키가 있어도 이 테스트는 Gemini 를 부르지 않는다 (키 없음 상황을 확인하는 테스트)
@SpringBootTest(properties = {"care.auto-call=false", "gemini.api-key="})
class LlmGuardTest {
    @Autowired Explainer explainer;
    @Autowired TypeClassifier classifier;


    @Test
    void 원문에_없는_숫자가_있으면_버린다() {
        String facts = "예상 420만원 · 보험 210만원 · 지원 30만원 · 실부담 180만원";
        assertThat(Explainer.numbersWithin("보험 210만원과 지원 30만원을 빼면 실부담은 180만원이에요", facts)).isTrue();
        assertThat(Explainer.numbersWithin("실부담은 약 150만원이에요", facts)).isFalse();
        assertThat(Explainer.numbersWithin("실부담은 1,800,000원이에요", "실부담 1800000원")).isTrue();
    }

    @Test
    void 가족_이름이_든_문장은_외부_AI로_보내지_않는다() {
        Incident inc = PlaybookRunnerTest.incident(IncidentType.ACUTE);
        assertThat(Explainer.namesPerson(inc, "효도 알림 · 오늘은 민지님 차례")).isTrue();
        assertThat(Explainer.namesPerson(inc, "김순자 어머님 기록")).isTrue();
        assertThat(Explainer.namesPerson(inc, "실부담 180만원")).isFalse();
    }

    @Test
    void 키가_없으면_부르지_않고_코드_문장을_그대로_쓴다() {
        assertThat(explainer.enabled()).isFalse();
        assertThat(explainer.polish(null, Model.AgentKind.COST, "실부담 180만원", java.util.List.of())).isEqualTo("실부담 180만원");
    }

    @Test
    void 메모에서_사고_종류를_읽는다() {
        assertThat(classifier.classify("계단에서 넘어지셔서 손목이 부러진 것 같대요")).isEqualTo(IncidentType.FRACTURE);
        assertThat(classifier.classify("아침부터 어디 계신지 모르겠어요")).isEqualTo(IncidentType.MISSING);
        assertThat(classifier.classify("가슴이 아프고 말이 어눌하세요")).isEqualTo(IncidentType.ACUTE);
        assertThat(classifier.classify("요즘 같은 말을 반복하세요")).isEqualTo(IncidentType.COGNITIVE);
        assertThat(classifier.classify("사흘째 전화를 안 받으세요")).isEqualTo(IncidentType.ISOLATION);
        assertThat(classifier.classify("뭔가 이상해요")).isEqualTo(IncidentType.ACUTE); // 모르면 응급실부터
    }
}
