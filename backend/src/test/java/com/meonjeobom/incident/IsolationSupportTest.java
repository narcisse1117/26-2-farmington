package com.meonjeobom.incident;

import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.IsolationSupport.Income;
import com.meonjeobom.incident.IsolationSupport.Verdict;
import com.meonjeobom.incident.Model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 심리고립 비용 (계획서 표 8 ⑤): 질문 하나로 정부 지원 대상을 가르고, 동네 안부 서비스를 겁주지 않는 말로 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class IsolationSupportTest {
    @Autowired IncidentService incidents;
    @Autowired IsolationSupport support;
    @Autowired CustomCare care;

    @BeforeEach
    void clean() { incidents.reset(); }

    long reachedIsolation() {
        long id = incidents.open(1, 101, IncidentType.ISOLATION, "사흘째 전화를 안 받으세요", null).incidentId();
        incidents.await(id);
        incidents.reached(id, 102);
        incidents.await(id);
        return id;
    }

    AgentLane cost(long id) { return incidents.view(id).agents().stream().filter(a -> a.agent() == AgentKind.COST).findFirst().orElseThrow(); }

    @Test
    void 답하기_전에는_질문을_띄우고_겁주는_말은_쓰지_않는다() {
        long id = reachedIsolation();
        AgentLane c = cost(id);
        assertThat(c.headline()).contains("질문 하나에 답하면");
        assertThat(c.findings()).hasSizeGreaterThanOrEqualTo(4)
                .allMatch(f -> !f.text().contains("고독사") && !f.text().contains("고립"));
        assertThat(c.headline()).doesNotContain("고독사").doesNotContain("고립");
        IsolationSupport.View v = support.view(id);
        assertThat(v.income()).isNull();
        assertThat(v.options()).containsExactly("기초생활수급", "기초연금만", "둘 다 아니에요", "잘 몰라요");
        // 금액은 원문이 있을 때만 · 없으면 지어내지 않는다
        assertThat(v.programs()).allMatch(p -> p.amount() != null && (p.amount().startsWith("지원 내용 · ") || p.amount().equals("금액은 복지로 원문 확인 중") || p.amount().startsWith("돈이 아니라 서비스로")));
    }

    @Test
    void 기초연금만이면_맞춤돌봄_응급안심_노인일자리는_되고_에너지바우처는_아니다() {
        long id = reachedIsolation();
        IsolationSupport.View v = support.answer(id, 101, "기초연금만");
        assertThat(v.income()).isEqualTo("PENSION");
        assertThat(v.programs()).filteredOn(p -> p.name().equals("에너지바우처")).allMatch(p -> p.verdict().equals("NO"));
        assertThat(v.programs()).filteredOn(p -> !p.name().equals("에너지바우처")).allMatch(p -> p.verdict().equals("CAN"));
        assertThat(cost(id).headline()).startsWith("어머님이 받을 수 있는 지원 3가지");
        assertThat(v.programs().get(v.programs().size() - 1).name()).isEqualTo("에너지바우처");   // 대상 아닌 것은 맨 뒤
        // 비용 칸도 바뀐다 · 관제에는 금액·판정이 안 간다
        IncidentView ops = incidents.allForOps().stream().filter(x -> x.incidentId() == id).findFirst().orElseThrow();
        AgentLane opsCost = ops.agents().stream().filter(a -> a.agent() == AgentKind.COST).findFirst().orElseThrow();
        assertThat(opsCost.findings()).isEmpty();
        assertThatThrownBy(() -> support.answer(id, 101, "몰라")).isInstanceOf(CareException.class);
    }

    @Test
    void 판정_규칙() {
        assertThat(IsolationSupport.verdict("WLF00000072", Income.BASIC)).isEqualTo(Verdict.CAN);
        assertThat(IsolationSupport.verdict("WLF00000072", Income.UNKNOWN)).isEqualTo(Verdict.CHECK);
        assertThat(IsolationSupport.verdict("WLF00003191", Income.NONE)).isEqualTo(Verdict.NO);
        assertThat(IsolationSupport.verdict("WLF00001155", Income.BASIC)).isEqualTo(Verdict.CHECK);   // 생계급여면 공익활동 말고 다른 유형
        assertThat(IsolationSupport.verdictText("WLF00001155", Verdict.CHECK, Income.BASIC)).contains("다른 유형");
    }

    @Test
    void 동네_안부_서비스는_하는_일로_부르고_원래_이름은_출처에만() {
        assertThat(IsolationSupport.friendly("고독사 예방 안부확인 사업")).isEqualTo("안부 전화·방문");
        assertThat(IsolationSupport.friendly("저소득 1인가구 안부확인 건강음료 지원사업")).isEqualTo("건강음료 배달하며 안부 확인");
        assertThat(IsolationSupport.friendly("AI 안부 서비스")).isEqualTo("AI 안부 전화");
        assertThat(IsolationSupport.friendly("노인 맞춤 돌봄 서비스")).isNull();
        long id = reachedIsolation();
        assertThat(support.view(id).local()).isNotEmpty()
                .allMatch(l -> !l.name().contains("고독사") && !l.name().contains("고립"))
                .allMatch(l -> l.source().contains(" · "));
    }

    @Test
    void 맞춤돌봄_신청하러_갈_때_같이_물어볼_지원이_붙는다() {
        long id = reachedIsolation();
        support.answer(id, 101, "기초생활수급");
        CustomCare.View v = care.apply(id, 101, null);
        assertThat(v.askAlso()).contains("에너지바우처", "응급안전안심서비스").doesNotContain("노인맞춤돌봄");
        assertThat(incidents.view(id).timeline()).anyMatch(t -> t.text().contains("같이 물어볼 지원"));
    }
}
