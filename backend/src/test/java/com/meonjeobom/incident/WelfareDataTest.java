package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.data.Welfare;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import static org.assertj.core.api.Assertions.assertThat;

/** 공동주최 데이터: 한국사회보장정보원 중앙부처복지서비스. 지원 제도의 출처가 복지로 서비스 ID가 된다 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class WelfareDataTest {
    @Autowired IncidentService incidents;
    @Autowired Welfare welfare;

    @BeforeEach
    void clean() { incidents.reset(); }

    @Test
    void 받은_서비스_목록이_있다() {
        assertThat(welfare.source()).startsWith("한국사회보장정보원 중앙부처복지서비스 API");
        assertThat(welfare.all()).hasSizeGreaterThan(100);
        assertThat(welfare.find("WLF00005442")).get().extracting(Welfare.Service::name).isEqualTo("긴급돌봄 지원사업");
    }

    @Test
    void 골절이면_긴급돌봄이_복지로_출처로_붙는다() {
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "넘어져서 무릎을 다치셨어요", null).incidentId();
        incidents.await(id);
        IncidentView v = incidents.view(id);
        AgentLane admin = v.agents().stream().filter(a -> a.agent() == AgentKind.ADMIN).findFirst().orElseThrow();
        assertThat(admin.findings()).anyMatch(f -> f.text().startsWith("긴급돌봄 지원사업")
                && f.source().label().contains("한국사회보장정보원") && f.source().label().contains("WLF00005442"));
        assertThat(admin.findings()).anyMatch(f -> f.text().startsWith("노인 무릎인공관절 수술 지원"));
        assertThat(admin.findings()).anyMatch(f -> f.text().startsWith("긴급복지 의료지원") && f.source().label().contains("WLF00003179"));
    }

    @Test
    void 사연3_간병_길_세_가지와_병원에_낼_신청서() {
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "넘어져서 무릎을 다치셨어요", null).incidentId();
        incidents.await(id);
        IncidentView v = incidents.view(id);
        AgentLane admin = v.agents().stream().filter(a -> a.agent() == AgentKind.ADMIN).findFirst().orElseThrow();
        assertThat(admin.findings()).anyMatch(f -> f.text().startsWith("① 간호·간병통합서비스 병동"))
                .anyMatch(f -> f.text().startsWith("② 긴급돌봄 지원사업") && f.source().label().contains("WLF00005442"))
                .anyMatch(f -> f.text().startsWith("③ 개인 간병인 요청 조건 초안"));
        assertThat(v.timeline()).anyMatch(t -> t.text().startsWith("간병 길 3가지를 정리했어요"));
        assertThat(incidents.forms(id)).extracting(AdminForms.FormView::formId).contains("INTEGRATED_NURSING", "EMERGENCY_CARE");
    }

    @Test
    void 사연3_골절은_수술실이_빈_응급실을_먼저_놓는다() {
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "넘어져서 무릎을 다치셨어요", null).incidentId();
        incidents.await(id);
        IncidentView v = incidents.view(id);
        assertThat(v.first().items()).hasSize(3).allMatch(i -> i.detail().contains("수술실 빈 곳 있음"));
        assertThat(v.timeline()).anyMatch(t -> t.text().startsWith("수술실이 빈 응급실 먼저 3곳을 찾았어요"));
        // 급성통증은 그대로 가까운 순 (수술실 표시 없음)
        incidents.reset();
        long a = incidents.open(1, 101, IncidentType.ACUTE, "가슴이 아파요", null).incidentId();
        incidents.await(a);
        assertThat(incidents.view(a).first().items()).noneMatch(i -> i.detail().contains("수술실"));
    }
}
