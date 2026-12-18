package com.meonjeobom.recovery;

import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.IncidentService;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.AgentKind;
import com.meonjeobom.incident.Model.IncidentType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 계획서 표 8 ① 치료·회복: 두뇌 체조. 문제·정답·채점은 코드, 점수 추세는 진단이 아니다 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class BrainTrainingTest {
    @Autowired BrainTraining brain;
    @Autowired IncidentService incidents;

    @BeforeEach
    void clean() { brain.reset(); incidents.reset(); }

    @Test
    void 하루_3문제_코드가_채점한다() {
        var t = brain.today(1);
        assertThat(t.questions()).hasSize(3).allMatch(q -> q.options().size() == 3);
        assertThat(t.done()).isFalse();
        String right = BrainTraining.right(LocalDate.now(), "day");
        var a = brain.answer(1, "day", right);
        assertThat(a.correct()).isTrue();
        var b = brain.answer(1, "calc", "0");
        assertThat(b.correct()).isFalse();
        assertThat(b.say()).startsWith("괜찮아요, 정답은");
        assertThatThrownBy(() -> brain.answer(1, "day", right)).isInstanceOf(CareException.class);
        brain.answer(1, "sort", "(모름)");
        assertThat(brain.today(1).done()).isTrue();
        // 예시 6일(3·3·2·3·2·2) + 오늘 1점 → 앞 3일 평균 2.7 · 뒤 4일 평균 2.0 → 떨어짐 → 검진 권유
        var r = brain.report(1, 7);
        assertThat(r.days()).hasSize(7);
        assertThat(r.trend()).startsWith("조금 떨어졌어요");
        assertThat(r.flag()).contains("치매안심센터");
        assertThat(r.note()).contains("진단이 아니에요").contains("시연 예시");
    }

    @Test
    void 인지장애_치료회복_줄에_두뇌_체조() {
        long id = incidents.open(1, 101, IncidentType.COGNITIVE, "같은 말을 반복하세요", null).incidentId();
        incidents.await(id);
        IncidentView v = incidents.view(id);
        var care = v.agents().stream().filter(a -> a.agent() == AgentKind.CARE).findFirst().orElseThrow();
        assertThat(care.findings()).anyMatch(f -> f.text().startsWith("두뇌 체조 하루 3문제"))
                .anyMatch(f -> f.text().startsWith("사고 전 기록 · 최근 7일 6번 · 평균 2.5/3점"));
        assertThat(v.timeline()).anyMatch(t -> t.text().startsWith("두뇌 체조(하루 3문제)를 켰어요"));
    }
}
