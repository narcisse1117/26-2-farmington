package com.meonjeobom.incident;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.incident.Model.IncidentType;
import com.meonjeobom.incident.Model.Health;
import com.meonjeobom.incident.data.Profiles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 행정 에이전트: 받을 수 있는 지원 제도마다 신청서 초안을 만든다. 칸은 코드가 채우고(주민번호·계좌는 비워 두고 직접 적게),
 * 신청 사유는 템플릿(Gemini 가 있으면 다듬음). 제출은 가족이 하고 '냈어요'를 누르면 기록에 남는다.
 */
@SpringBootTest(properties = {"care.auto-call=false"})
@AutoConfigureMockMvc
class AdminFormsTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired IncidentService incidents;
    @Autowired Profiles profiles;

    @BeforeEach
    void reset() { incidents.reset(); }

    JsonNode forms(long id) throws Exception {
        return json.readTree(mvc.perform(get("/api/guardian/incidents/" + id + "/forms")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    static JsonNode form(JsonNode list, String id) {
        for (JsonNode f : list) if (f.get("formId").asText().equals(id)) return f;
        return null;
    }

    static String field(JsonNode form, String label) {
        for (JsonNode f : form.get("fields")) if (f.get("label").asText().equals(label)) return f.path("value").isNull() ? null : f.path("value").asText();
        throw new AssertionError("칸 없음: " + label);
    }

    @Test
    void 입원하면_긴급복지와_장기요양_신청서_초안() throws Exception {
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "화장실에서 넘어지셨어요", null).incidentId();
        incidents.await(id);
        JsonNode list = forms(id);
        JsonNode em = form(list, "EMERGENCY_WELFARE_MEDICAL");
        assertThat(em).isNotNull();
        assertThat(field(em, "대상자")).contains("김순자");
        assertThat(field(em, "주민등록번호")).isNull();          // 저장하지 않고 직접 적게
        assertThat(em.get("fields").toString()).contains("\"mine\":true");
        assertThat(field(em, "사고")).contains("외상골절");
        assertThat(em.get("reason").asText()).contains("외상골절").doesNotContain("김순자"); // 사유에 이름을 넣지 않음
        assertThat(em.get("office").asText()).isNotBlank();
        assertThat(em.get("attachments")).isNotEmpty();
        assertThat(form(list, "LTC_GRADE")).isNotNull();          // 시연 가구 등급 '없음'
        assertThat(form(list, "DISCHARGE_SHORT_CARE")).isNull(); // 퇴원 전이라 아직
        // 행정 에이전트 레인에 초안을 만들었다고 남는다
        assertThat(incidents.view(id).agents()).anySatisfy(a -> {
            assertThat(a.agent().toString()).isEqualTo("ADMIN");
            assertThat(a.findings().toString()).contains("신청서 초안");
        });

        incidents.discharge(id, 101, LocalDate.now().plusDays(5));
        incidents.await(id);
        list = forms(id);
        assertThat(field(form(list, "DISCHARGE_SHORT_CARE"), "퇴원 예정일")).isEqualTo(LocalDate.now().plusDays(5).toString());
        assertThat(form(list, "CATASTROPHIC_MEDICAL")).isNotNull();

        mvc.perform(post("/api/guardian/incidents/" + id + "/forms/EMERGENCY_WELFARE_MEDICAL/submitted")
                .contentType(MediaType.APPLICATION_JSON).content("{\"guardianId\":102}")).andExpect(status().isOk());
        assertThat(form(forms(id), "EMERGENCY_WELFARE_MEDICAL").get("submittedBy").asText()).isEqualTo("김민수");
        assertThat(incidents.view(id).timeline()).anySatisfy(t -> assertThat(t.text()).contains("긴급복지 의료지원").contains("냈어요"));
    }

    @Test
    void 장기요양_등급이_있으면_신청서_대신_이용_안내() throws Exception {
        Health h = profiles.healthRaw(1);
        profiles.saveHealth(1, new Health(null, null, null, null, null, "3등급"));
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "넘어지셨어요", null).incidentId();
        incidents.await(id);
        assertThat(form(forms(id), "LTC_GRADE")).isNull();
        assertThat(incidents.view(id).agents()).anySatisfy(a -> {
            assertThat(a.agent().toString()).isEqualTo("ADMIN");
            assertThat(a.findings().toString()).contains("3등급").contains("방문요양");
        });
        profiles.saveHealth(1, new Health(null, null, null, null, null, h.careGrade() == null ? "" : h.careGrade()));
    }

    @Test
    void 인지장애와_심리고립도_맞는_신청서() throws Exception {
        long id = incidents.open(1, 101, IncidentType.COGNITIVE, "같은 말을 반복하세요", null).incidentId();
        incidents.await(id);
        assertThat(form(forms(id), "DEMENTIA_SUPPORT")).isNotNull();
        incidents.reset();
        long iso = incidents.open(1, 101, IncidentType.ISOLATION, "사흘째 전화를 안 받으세요", null).incidentId();
        incidents.await(iso);
        assertThat(form(forms(iso), "SENIOR_CUSTOM_CARE")).isNotNull();
        assertThat(List.of()).isEmpty();
    }
}
