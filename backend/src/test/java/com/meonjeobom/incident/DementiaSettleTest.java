package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import static org.assertj.core.api.Assertions.assertThat;

/** 계획서 표 8 ① 비용: 국가 치매 검사비 지원 및 약제비 지원금 '선제적 정산' — 검진 전에 1년 비용·지원·가족 부담을 코드가 미리 계산하고 형제 분담까지 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class DementiaSettleTest {
    @Autowired IncidentService incidents;

    @BeforeEach
    void clean() { incidents.reset(); }

    @Test
    void 검진_전에_1년_비용과_지원과_가족_부담을_미리_계산한다() {
        long id = incidents.open(1, 101, IncidentType.COGNITIVE, "같은 말을 반복하세요", null).incidentId();
        incidents.await(id);
        IncidentView v = incidents.view(id);
        assertThat(v.money()).isNotNull();
        Facts f = v.money().facts();
        // 진단 20만(실손 통원 20% 4만, 지원 15만) · 감별 40만(실손 8만, 지원 11만) · 약값·진료비 1년 60만(지원 36만)
        assertThat(f.estimate()).isEqualTo(1_200_000);
        assertThat(f.insuranceTotal()).isEqualTo(120_000);
        assertThat(f.supportTotal()).isEqualTo(620_000);
        assertThat(f.net()).isEqualTo(460_000);
        AgentLane cost = v.agents().stream().filter(a -> a.agent() == AgentKind.COST).findFirst().orElseThrow();
        assertThat(cost.findings()).anyMatch(x -> x.text().startsWith("미리 정산 · ") && x.text().contains("46만원"));
        assertThat(cost.findings()).anyMatch(x -> x.text().contains("소득 확인"));
    }

    @Test
    void 형제_분담안을_요청하면_만들어진다() {
        long id = incidents.open(1, 101, IncidentType.COGNITIVE, "같은 말을 반복하세요", null).incidentId();
        incidents.await(id);
        incidents.requestSplit(id, 101, "EQUAL");
        assertThat(incidents.view(id).money().split()).isNotNull();
    }
}
