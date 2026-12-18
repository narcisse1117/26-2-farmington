package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** 계획서 표 8 ③ 중재: 비용 정산 리포트로 형제간 분담금 확정 — 회복 장소가 정해지면 중재 에이전트가 분담안을 먼저 낸다 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class AutoSplitTest {
    @Autowired IncidentService incidents;

    @BeforeEach
    void clean() { incidents.reset(); }

    @Test
    void 회복_장소가_정해지면_입원비와_회복비를_합쳐_분담안을_먼저_낸다() {
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "넘어지셨어요", null).incidentId();
        incidents.await(id);
        incidents.chooseFirst(id, 101, incidents.view(id).first().items().get(0).name());
        incidents.await(id);
        incidents.discharge(id, 101, LocalDate.now().plusDays(5));
        incidents.await(id);
        IncidentView v = incidents.view(id);
        assertThat(v.money().split()).isNull();   // 정하기 전엔 없음
        DecisionCard d = v.decisions().stream().filter(x -> !"DECIDED".equals(x.state())).findFirst().orElseThrow();
        Option b = d.options().stream().filter(o -> o.key().equals("B")).findFirst().orElseThrow();
        v = incidents.vote(id, d.decisionId(), 101, "B");

        Split s = v.money().split();
        assertThat(s).isNotNull();
        assertThat(s.state()).isEqualTo("PROPOSED");
        long base = v.money().facts().net() + b.burden();
        assertThat(s.plan().stream().mapToLong(SplitShare::amount).sum()).isEqualTo(base);
        assertThat(s.explain()).contains("입원 실부담").contains("회복");
        assertThat(v.timeline()).anyMatch(t -> t.who().equals("MEDIATOR") && t.text().startsWith("분담안"));
        // 정해지면 형제 브리핑을 다시: 투표는 빠지고 분담안 동의 현황이 들어감, 중재 칸 제목도 새 브리핑으로 (0/3명 같은 지난 숫자가 남지 않게)
        var brief = v.timeline().stream().filter(t -> t.who().equals("MEDIATOR") && t.text().startsWith("형제 브리핑")).reduce((a, x) -> x).orElseThrow();
        assertThat(brief.text()).contains("분담안 · 동의 0/3명").doesNotContain("투표 · ");
        assertThat(v.agents().stream().filter(a -> a.agent() == AgentKind.MEDIATOR).findFirst().orElseThrow().headline()).isEqualTo(brief.text());

        // 방식을 바꿔 다시 요청해도 같은 기준(입원 + 회복)으로
        v = incidents.requestSplit(id, 102, "EQUAL");
        assertThat(v.money().split().plan().stream().mapToLong(SplitShare::amount).sum()).isEqualTo(base);
    }
}
