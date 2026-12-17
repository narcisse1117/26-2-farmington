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
}
