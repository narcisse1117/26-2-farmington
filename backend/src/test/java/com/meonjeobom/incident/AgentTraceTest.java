package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.TraceItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 에이전트 생각 흐름: 들은 말 → 고른 사고 → 계획 → 부른 에이전트 → 쓴 도구·데이터 → 끝. 관제에도 가므로 증상·금액은 없다 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class AgentTraceTest {
    @Autowired DemoReplay replay;
    @Autowired IncidentService incidents;

    @BeforeEach
    void clean() { incidents.reset(); }

    @Test
    void 급성통증_시연의_생각_흐름() {
        IncidentView v = replay.runNow("acute");
        List<TraceItem> t = v.trace();
        assertThat(t.get(0).kind()).isEqualTo("HEARD");
        assertThat(t.get(0).text()).contains("들은 말 → 단서 ").contains("코드 규칙 판정: 응급 · 급성통증");
        assertThat(t).extracting(TraceItem::kind).contains("START", "PLAN", "CALL", "TOOL", "DONE", "HANDOFF");
        assertThat(t).anyMatch(x -> x.kind().equals("TOOL") && x.text().startsWith("가까운 응급실 + 실시간 병상") && x.text().contains("ms"));
        assertThat(t).anyMatch(x -> x.kind().equals("CALL") && x.text().contains("결과를 받아 시작"));
        assertThat(t).anyMatch(x -> x.text().contains("재활 기관 연결"));

        IncidentView ops = incidents.allForOps().stream().filter(i -> i.incidentId() == v.incidentId()).findFirst().orElseThrow();
        assertThat(ops.trace()).isNotEmpty()
                .noneMatch(x -> x.text().contains("뒷목") || x.text().contains("어지러") || x.text().contains("토했") || x.text().contains("만원") || x.text().contains("만 원"));
    }

    @Test
    void 총괄은_AI라고_부르지_않고_보험_출처는_캡처라고_적는다() {
        IncidentView v = replay.runNow("fracture");
        assertThat(v.trace()).noneMatch(x -> x.who().contains("총괄 AI") || x.text().contains("총괄 AI"));
        assertThat(v.trace()).anyMatch(x -> x.who().equals(IncidentService.ORCH) && x.kind().equals("PLAN"));
        var sources = v.agents().stream().flatMap(l -> l.findings().stream()).filter(f -> f.source() != null).map(f -> f.source().label()).toList();
        assertThat(sources).anyMatch(l -> l.startsWith("가족이 올린 보험 캡처"));
        assertThat(sources).noneMatch(l -> l.matches(".*약관 \\S*\\d.*"));
    }

    @Test
    void 예방_에이전트가_먼저_감지를_보고하고_치료회복에_넘긴다() {
        IncidentView v = replay.runNow("acute");
        var prevent = v.agents().stream().filter(l -> l.agent() == Model.AgentKind.PREVENT).findFirst().orElseThrow();
        assertThat(prevent.findings()).anyMatch(f -> f.text().startsWith("감지 경로 · AI 안부전화"));
        assertThat(prevent.findings()).anyMatch(f -> f.text().contains("코드 규칙") && f.text().contains("AI가 판정하지 않음"));
        assertThat(v.timeline()).anyMatch(t -> t.text().contains("위험 신호") && t.text().contains("개를 감지 → 급성통증 대응을 열었어요"));
        assertThat(v.orchestrator().handoffs()).anyMatch(h -> h.from().equals("PREVENT") && h.to().equals("CARE") && h.what().equals("감지한 위험 신호와 사고 종류"));
        List<TraceItem> t = v.trace();
        int detect = indexOf(t, x -> x.who().equals("예방 에이전트") && x.kind().equals("DONE"));
        int er = indexOf(t, x -> x.text().startsWith("가까운 응급실"));
        assertThat(detect).isGreaterThanOrEqualTo(0).isLessThan(er);
    }

    private static int indexOf(List<TraceItem> t, java.util.function.Predicate<TraceItem> p) {
        for (int i = 0; i < t.size(); i++) if (p.test(t.get(i))) return i;
        return -1;
    }
}
