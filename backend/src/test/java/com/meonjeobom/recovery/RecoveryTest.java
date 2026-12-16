package com.meonjeobom.recovery;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.incident.IncidentService;
import com.meonjeobom.incident.Model.IncidentType;
import com.meonjeobom.incident.data.Profiles;
import com.meonjeobom.push.Notifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 치료·회복 + 예방: 부모님이 '오늘 할 일'에서 누른 약·몸 상태가 서버에 쌓이고,
 * 예방 에이전트가 7일 회복 경과 리포트로 묶어 자녀에게 준다. '아파요'는 바로 가족에게 알린다.
 */
@SpringBootTest(properties = {"care.auto-call=false",
        "spring.datasource.url=jdbc:h2:mem:recoverytest;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"})
@AutoConfigureMockMvc
@DirtiesContext
class RecoveryTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired RecoveryService recovery;
    @Autowired IncidentService incidents;
    @Autowired Profiles profiles;
    @Autowired Notifier notifier;

    @BeforeEach
    void reset() {
        incidents.reset();
        recovery.forget(1);
    }

    JsonNode post(String path, String body) throws Exception {
        return json.readTree(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    @Test
    void 부모님이_누른_기록이_오늘_화면에_남는다() throws Exception {
        String med = profiles.healthRaw(1).medicines().get(0);
        post("/api/senior/1/today", "{\"kind\":\"MED\",\"value\":\"" + med + "\",\"done\":true}");
        JsonNode t = post("/api/senior/1/today", "{\"kind\":\"FEEL\",\"value\":\"좋아요\"}");
        assertThat(t.get("medsTaken").toString()).contains(med);
        assertThat(t.get("feel").asText()).isEqualTo("좋아요");
        assertThat(t.get("medicines").size()).isEqualTo(profiles.healthRaw(1).medicines().size());
        // 다시 누르면 취소
        t = post("/api/senior/1/today", "{\"kind\":\"MED\",\"value\":\"" + med + "\",\"done\":false}");
        assertThat(t.get("medsTaken")).isEmpty();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/senior/1/today")
                .contentType(MediaType.APPLICATION_JSON).content("{\"kind\":\"FEEL\",\"value\":\"최고\"}")).andExpect(status().isBadRequest());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/senior/1/today")
                .contentType(MediaType.APPLICATION_JSON).content("{\"kind\":\"MED\",\"value\":\"없는약\",\"done\":true}")).andExpect(status().isBadRequest());
    }

    @Test
    void 일주일_기록을_숫자로_묶은_리포트() throws Exception {
        var meds = profiles.healthRaw(1).medicines(); // 3개
        LocalDate today = LocalDate.now();
        for (int d = 6; d >= 0; d--) {
            LocalDate day = today.minusDays(d);
            int take = d == 3 ? 0 : (d == 2 ? 2 : 3); // 하루는 하나도 안 드심, 하루는 2개
            for (int i = 0; i < take; i++) recovery.record(1, day, "MED", meds.get(i), true);
            recovery.record(1, day, "FEEL", d == 1 ? "아파요" : d == 4 ? "보통" : "좋아요", true);
            if (d % 2 == 0) recovery.record(1, day, "EXERCISE", null, true);
        }
        JsonNode r = json.readTree(mvc.perform(get("/api/guardian/parents/1/recovery")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(r.get("medsTaken").asInt()).isEqualTo(5 * 3 + 2);
        assertThat(r.get("medsExpected").asInt()).isEqualTo(21);
        assertThat(r.get("adherence").asInt()).isEqualTo(81); // 17/21
        assertThat(r.get("feel").get("좋아요").asInt()).isEqualTo(5);
        assertThat(r.get("feel").get("아파요").asInt()).isEqualTo(1);
        assertThat(r.get("exerciseDays").asInt()).isEqualTo(4);
        assertThat(r.get("days").size()).isEqualTo(7);
        assertThat(r.get("flags").toString()).contains("약을 하나도 안 드신 날 1일");
        assertThat(r.get("headline").asText()).contains("81%");
    }

    @Test
    void 아파요는_바로_가족에게_알리고_사고_기록에도_남긴다() throws Exception {
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "넘어지셨어요", null).incidentId();
        incidents.await(id);
        post("/api/senior/1/today", "{\"kind\":\"FEEL\",\"value\":\"아파요\"}");
        assertThat(notifier.recent()).anySatisfy(s -> {
            assertThat(s.push().body()).contains("아파요");
            assertThat(s.to()).contains(101L, 102L, 103L);
        });
        assertThat(incidents.view(id).timeline()).anySatisfy(t -> {
            assertThat(t.who()).isEqualTo("PREVENT");
            assertThat(t.text()).contains("아파요");
        });
    }

    @Test
    void 약_지병_공유를_끄면_리포트를_볼_수_없다() throws Exception {
        profiles.saveConsent(1, false, null, null);
        mvc.perform(get("/api/guardian/parents/1/recovery")).andExpect(status().isBadRequest());
        profiles.resetDemo();
    }
}
