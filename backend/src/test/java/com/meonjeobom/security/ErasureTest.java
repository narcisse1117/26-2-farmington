package com.meonjeobom.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.incident.IncidentService;
import com.meonjeobom.incident.data.Profiles;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 탈퇴·부모님 등록 해제·동의 철회 때 그 사람 데이터가 남지 않는다. 끝난 사고는 보관 기한이 지나면 지운다 */
@SpringBootTest(properties = {"auth.show-code=true", "care.auto-call=false",
        "spring.datasource.url=jdbc:h2:mem:erasetest;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"})
@AutoConfigureMockMvc
@DirtiesContext
class ErasureTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired IncidentService incidents;
    @Autowired Profiles profiles;

    JsonNode body(ResultActions r) throws Exception { return json.readTree(r.andReturn().getResponse().getContentAsString()); }

    MockHttpServletRequestBuilder js(MockHttpServletRequestBuilder b, Object o, String token) throws Exception {
        b = b.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(o));
        return token == null ? b : b.header("Authorization", "Bearer " + token);
    }

    record Family(String token, long gid, long sid, String linkCode, String invite) {}

    Family family(String phone, String parentPhone) throws Exception {
        String code = body(mvc.perform(js(post("/api/auth/code"), Map.of("phone", phone), null))).get("devCode").asText();
        String t = body(mvc.perform(js(post("/api/auth/verify"), Map.of("phone", phone, "code", code), null))).get("token").asText();
        long gid = body(mvc.perform(js(post("/api/accounts/guardians"), Map.of("name", "자녀" + phone.substring(9), "phone", phone), t))).get("guardianId").asLong();
        JsonNode p = body(mvc.perform(js(post("/api/accounts/guardians/" + gid + "/parents"),
                Map.of("name", "부모" + phone.substring(9), "phone", parentPhone, "dong", "약수동", "address", "약수동 3통", "relation", "딸"), t)).andExpect(status().isOk()));
        return new Family(t, gid, p.get("seniorId").asLong(), p.get("linkCode").asText(), p.get("inviteCode").asText());
    }

    @Test
    void 부모님_등록을_지우면_사고_동의_보험_건강이_모두_없어진다() throws Exception {
        Family f = family("010-3100-0001", "010-3100-9001");
        String st = body(mvc.perform(js(post("/api/accounts/seniors/link"), Map.of("code", f.linkCode()), null))).get("token").asText();
        mvc.perform(js(put("/api/senior/" + f.sid() + "/consent"), Map.of("health", true, "insurance", true, "callSummary", true), st)).andExpect(status().isOk());
        mvc.perform(js(put("/api/guardian/parents/" + f.sid() + "/health"), Map.of("conditions", java.util.List.of("고혈압")), f.token())).andExpect(status().isOk());
        mvc.perform(post("/api/guardian/parents/" + f.sid() + "/insurance/demo").header("Authorization", "Bearer " + f.token())).andExpect(status().isOk());
        mvc.perform(js(post("/api/guardian/parents/" + f.sid() + "/incidents"), Map.of("guardianId", f.gid(), "type", "FRACTURE"), f.token())).andExpect(status().isOk());

        mvc.perform(delete("/api/accounts/guardians/" + f.gid() + "/parents/" + f.sid()).header("Authorization", "Bearer " + f.token())).andExpect(status().isOk());

        assertThat(incidents.openOf(f.sid())).isEmpty();
        assertThat(profiles.consent(f.sid()).insurance()).isFalse();
        assertThat(profiles.policiesRaw(f.sid())).isEmpty();
        assertThat(profiles.healthRaw(f.sid())).isNull();
        mvc.perform(get("/api/senior/" + f.sid() + "/consent").header("Authorization", "Bearer " + st)).andExpect(status().isUnauthorized()); // 부모님 폰 토큰도 끊김
        mvc.perform(get("/api/guardian/parents/" + f.sid() + "/status").header("Authorization", "Bearer " + f.token())).andExpect(status().isForbidden());
        assertThat(body(mvc.perform(get("/api/accounts/guardians/" + f.gid()).header("Authorization", "Bearer " + f.token()))).get("parents")).isEmpty();
    }

    @Test
    void 탈퇴하면_계정과_토큰이_없어지고_혼자였던_부모님도_지운다() throws Exception {
        Family a = family("010-3200-0001", "010-3200-9001");
        // 형제가 함께 있는 부모님은 남는다
        Family b = family("010-3200-0002", "010-3200-9002");
        mvc.perform(js(post("/api/accounts/guardians/" + a.gid() + "/join"), Map.of("inviteCode", b.invite(), "relation", "아들"), a.token())).andExpect(status().isOk());

        mvc.perform(delete("/api/accounts/guardians/" + a.gid()).header("Authorization", "Bearer " + a.token())).andExpect(status().isOk());

        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + a.token())).andExpect(status().isUnauthorized());
        assertThat(profiles.family(b.sid())).extracting(g -> g.id()).containsExactly(b.gid());
        mvc.perform(get("/api/guardian/parents/" + b.sid() + "/status").header("Authorization", "Bearer " + b.token())).andExpect(status().isOk());
        // a 혼자였던 부모님은 없어짐 → 같은 번호로 다시 가입하면 새 계정
        String code = body(mvc.perform(js(post("/api/auth/code"), Map.of("phone", "010-3200-0001"), null))).get("devCode").asText();
        assertThat(body(mvc.perform(js(post("/api/auth/verify"), Map.of("phone", "010-3200-0001", "code", code), null))).get("kind").asText()).isEqualTo("PHONE");
        // 남의 계정은 못 지운다, 시연 가구는 못 지운다
        mvc.perform(delete("/api/accounts/guardians/" + b.gid()).header("Authorization", "Bearer " + a.token())).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/accounts/guardians/" + b.gid() + "/parents/1").header("Authorization", "Bearer " + b.token())).andExpect(status().isForbidden());
    }

    @Test
    void 동의를_거두면_그_정보를_지운다() throws Exception {
        Family f = family("010-3300-0001", "010-3300-9001");
        String st = body(mvc.perform(js(post("/api/accounts/seniors/link"), Map.of("code", f.linkCode()), null))).get("token").asText();
        mvc.perform(js(put("/api/senior/" + f.sid() + "/consent"), Map.of("health", true, "insurance", true), st)).andExpect(status().isOk());
        mvc.perform(js(put("/api/guardian/parents/" + f.sid() + "/health"), Map.of("conditions", java.util.List.of("당뇨")), f.token())).andExpect(status().isOk());
        mvc.perform(post("/api/guardian/parents/" + f.sid() + "/insurance/demo").header("Authorization", "Bearer " + f.token())).andExpect(status().isOk());
        mvc.perform(js(put("/api/senior/" + f.sid() + "/consent"), Map.of("health", false, "insurance", false), st)).andExpect(status().isOk());
        assertThat(profiles.healthRaw(f.sid())).isNull();
        assertThat(profiles.policiesRaw(f.sid())).isEmpty();
    }

    @Test
    void 끝난_사고는_보관_기한이_지나면_지운다() throws Exception {
        Family f = family("010-3400-0001", "010-3400-9001");
        long id = body(mvc.perform(js(post("/api/guardian/parents/" + f.sid() + "/incidents"), Map.of("guardianId", f.gid(), "type", "ISOLATION"), f.token()))).get("incidentId").asLong();
        incidents.await(id);
        Family g = family("010-3400-0002", "010-3400-9002");
        long open = body(mvc.perform(js(post("/api/guardian/parents/" + g.sid() + "/incidents"), Map.of("guardianId", g.gid(), "type", "ISOLATION"), g.token()))).get("incidentId").asLong();
        mvc.perform(js(post("/api/guardian/incidents/" + id + "/close"), Map.of("guardianId", f.gid()), f.token())).andExpect(status().isOk());
        assertThat(incidents.purgeClosedBefore(LocalDateTime.now().minusDays(1))).isZero();
        assertThat(incidents.purgeClosedBefore(LocalDateTime.now().plusMinutes(1))).isEqualTo(1);
        assertThat(incidents.seniorOf(id)).isEmpty();
        assertThat(incidents.seniorOf(open)).isPresent(); // 진행 중인 사고는 그대로
    }
}
