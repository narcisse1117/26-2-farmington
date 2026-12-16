package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 발표 시연: 급성통증 대본은 AI 안부전화에서 시작하고, 관제에서 통화 결과를 넣어 볼 수도 있다 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@AutoConfigureMockMvc
@DirtiesContext
class CallWatchDemoTest {
    @Autowired DemoReplay replay;
    @Autowired IncidentService incidents;
    @Autowired MockMvc mvc;

    @BeforeEach
    void clean() { incidents.reset(); }

    @Test
    void 급성통증_대본은_안부전화_에이전트가_연다() {
        IncidentView v = replay.runNow("acute");
        assertThat(v.openedBy()).isEqualTo("안부전화 에이전트");
        assertThat(v.warning().title()).isEqualTo("뇌출혈 전조일 수 있는 신호");
        assertThat(v.orchestrator().trigger()).startsWith("AI 안부전화");
        assertThat(v.decisions().get(0).decided()).isEqualTo("B");
        IncidentView ops = incidents.allForOps().get(0);
        assertThat(ops.timeline()).noneMatch(t -> t.text().contains("혈압약") || t.text().contains("뒷목"));
    }

    @Test
    void 관제에서_통화_결과를_넣으면_에이전트가_판단한다() throws Exception {
        mvc.perform(post("/api/ops/demo/call").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"머리가 어지럽고, 아침엔 토했어. 뒷목이 너무 뻐근하네.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.level").value("EMERGENCY"))
                .andExpect(jsonPath("$.title").value("뇌출혈 전조일 수 있는 신호"));
        assertThat(incidents.openOf(1)).isPresent();
    }
}
