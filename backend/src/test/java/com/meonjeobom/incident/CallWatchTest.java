package com.meonjeobom.incident;

import com.meonjeobom.care.CareService;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.calc.RedFlagRules.Level;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 안부전화 에이전트: 통화에서 들은 말 → 위험 신호 → 응급이면 사람이 누르기 전에 급성통증 사고를 연다.
 * 판정은 코드 규칙, 문장은 템플릿 (키가 없어도 끝까지)
 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class CallWatchTest {
    @Autowired CallWatchAgent watch;
    @Autowired IncidentService incidents;
    @Autowired CareService care;

    static final String SAID = "머리가 어지럽고, 아침엔 토했어. 뒷목이 너무 뻐근하네.";

    @BeforeEach
    void clean() { incidents.reset(); }

    @Test
    void 응급_신호면_급성통증_사고를_스스로_열고_경고를_단다() {
        var heard = watch.hear(1, SAID);
        assertThat(heard.level()).isEqualTo(Level.EMERGENCY);
        IncidentView v = incidents.openView(1).orElseThrow();
        assertThat(v.type()).isEqualTo("ACUTE");
        assertThat(v.openedBy()).isEqualTo("안부전화 에이전트");

        Warning w = v.warning();
        assertThat(w.level()).isEqualTo("EMERGENCY");
        assertThat(w.title()).isEqualTo("뇌졸중·뇌출혈 의심 신호");
        assertThat(w.signs()).containsExactly("어지러움", "구토", "뒷목 뻐근함");
        assertThat(w.quotes()).containsExactly("어지럽", "토했", "뒷목이 너무 뻐근");
        assertThat(w.action()).startsWith("지금 바로 119");
        assertThat(w.note()).isEqualTo("진단이 아니라 경고예요");
        assertThat(w.via()).isEqualTo("AI 안부전화");

        assertThat(v.orchestrator().trigger()).startsWith("AI 안부전화 → 응급 위험 신호 → 급성통증");
        assertThat(v.timeline()).anyMatch(t -> t.who().equals("안부전화 에이전트") && t.text().contains("뇌졸중·뇌출혈 의심 신호"));

        // 첫 칸(응급실)까지 플레이북이 그대로 돈다
        incidents.await(v.incidentId());
        assertThat(incidents.view(v.incidentId()).first().items()).isNotEmpty();
    }

    @Test
    void 관제_화면에는_증상을_보내지_않는다() {
        watch.hear(1, SAID);
        IncidentView ops = incidents.allForOps().get(0);
        assertThat(ops.warning().signs()).isEmpty();
        assertThat(ops.warning().quotes()).isEmpty();
        assertThat(ops.warning().title()).isEqualTo("AI 안부전화 응급 신호");
        assertThat(ops.timeline()).noneMatch(t -> t.text().contains("뒷목") || t.text().contains("토했"));
        assertThat(ops.orchestrator().trigger()).doesNotContain("뒷목");
    }

    @Test
    void 부모님_화면에는_알렸다는_말과_119_안내() {
        watch.hear(1, SAID);
        var s = incidents.seniorView(1).orElseThrow();
        assertThat(s.alert()).contains("자녀").contains("119");
    }

    @Test
    void 살펴볼_정도면_사고를_열지_않는다() {
        var heard = watch.hear(1, "아침에 좀 어지러웠어");
        assertThat(heard.level()).isEqualTo(Level.WATCH);
        assertThat(incidents.openOf(1)).isEmpty();
        assertThat(watch.hear(1, "밥 잘 먹었어. 괜찮아").level()).isEqualTo(Level.NONE);
        assertThat(incidents.openOf(1)).isEmpty();
    }

    @Test
    void 이미_열린_사고가_있으면_새로_열지_않고_경고만_붙인다() {
        long id = incidents.open(1, 101, IncidentType.ACUTE, "가슴이 아프다고 하세요", null).incidentId();
        watch.hear(1, SAID);
        assertThat(incidents.openOf(1).orElseThrow().id).isEqualTo(id);
        assertThat(incidents.view(id).warning().title()).isEqualTo("뇌졸중·뇌출혈 의심 신호");
    }

    @Test
    void 통화가_끝나면_이벤트로_저절로_돈다() {
        care.callResult(1, true, SAID, "어머님 컨디션이 좋지 않으세요", List.of());
        assertThat(incidents.openOf(1)).isPresent();
        assertThat(incidents.openView(1).orElseThrow().warning()).isNotNull();
    }
}
