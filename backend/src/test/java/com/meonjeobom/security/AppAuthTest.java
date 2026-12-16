package com.meonjeobom.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 앱 로그인과 가족 권한: 전화번호 인증 → 토큰. 토큰은 자기 가족 것만 보고, 남의 이름(guardianId)으로 행동하지 못한다.
 * auth.required=true 일 때 토큰 없이는 앱 API를 못 쓴다.
 */
@SpringBootTest(properties = {"auth.required=true", "auth.show-code=true", "demo.login=true", "ops.key=k-ops", "care.auto-call=false",
        "spring.datasource.url=jdbc:h2:mem:authtest;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"})
@AutoConfigureMockMvc
@DirtiesContext
class AppAuthTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    JsonNode body(ResultActions r) throws Exception { return json.readTree(r.andReturn().getResponse().getContentAsString()); }

    MockHttpServletRequestBuilder js(MockHttpServletRequestBuilder b, Object o) throws Exception {
        return b.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(o));
    }

    String login(String phone) throws Exception {
        JsonNode sent = body(mvc.perform(js(post("/api/auth/code"), java.util.Map.of("phone", phone))).andExpect(status().isOk()));
        String code = sent.has("devCode") ? sent.get("devCode").asText() : "000000"; // 시연 번호는 000000
        JsonNode ok = body(mvc.perform(js(post("/api/auth/verify"), java.util.Map.of("phone", phone, "code", code))).andExpect(status().isOk()));
        return ok.get("token").asText();
    }

    static String bearer(String t) { return "Bearer " + t; }

    @Test
    void 토큰_없이는_앱_API를_못_쓴다() throws Exception {
        mvc.perform(get("/api/guardian/parents/1/incident")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/senior/1/consent")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/guardian/parents/1/incident").header("Authorization", "Bearer 없는토큰")).andExpect(status().isUnauthorized());
        // 관제 키가 있으면 된다 (대시보드 개발자 도구)
        mvc.perform(get("/api/guardian/parents/1/status").header("X-Ops-Key", "k-ops")).andExpect(status().isOk());
        // 카탈로그는 개인정보가 없어 열려 있다
        mvc.perform(get("/api/catalog/allergies")).andExpect(status().isOk());
    }

    @Test
    void 새_자녀는_인증하고_가입해서_자기_부모님만_본다() throws Exception {
        String t = login("010-7777-1234");
        JsonNode me = body(mvc.perform(get("/api/auth/me").header("Authorization", bearer(t))).andExpect(status().isOk()));
        assertThat(me.get("kind").asText()).isEqualTo("PHONE");

        JsonNode g = body(mvc.perform(js(post("/api/accounts/guardians"), java.util.Map.of("name", "최자녀", "phone", "010-7777-1234")).header("Authorization", bearer(t))).andExpect(status().isOk()));
        long gid = g.get("guardianId").asLong();
        assertThat(body(mvc.perform(get("/api/auth/me").header("Authorization", bearer(t)))).get("guardianId").asLong()).isEqualTo(gid);

        JsonNode p = body(mvc.perform(js(post("/api/accounts/guardians/" + gid + "/parents"),
                java.util.Map.of("name", "정할머니", "title", "어머님", "phone", "010-5555-0000", "dong", "약수동", "address", "약수동 2통", "relation", "아들", "careService", "NONE"))
                .header("Authorization", bearer(t))).andExpect(status().isOk()));
        long sid = p.get("seniorId").asLong();

        mvc.perform(get("/api/guardian/parents/" + sid + "/status").header("Authorization", bearer(t))).andExpect(status().isOk());
        // 남의 가족(시연 가구 1)은 못 본다
        mvc.perform(get("/api/guardian/parents/1/incident").header("Authorization", bearer(t))).andExpect(status().isForbidden());
        mvc.perform(get("/api/accounts/guardians/101").header("Authorization", bearer(t))).andExpect(status().isForbidden());
        // 다른 번호로 가입하려 하면 안 된다 (인증한 번호로만)
        String t2 = login("010-7777-9999");
        mvc.perform(js(post("/api/accounts/guardians"), java.util.Map.of("name", "가짜", "phone", "010-7777-1234")).header("Authorization", bearer(t2))).andExpect(status().isForbidden());

        // 부모님 폰: 네 자리 연결 번호로 들어오면 부모님 토큰
        JsonNode linked = body(mvc.perform(js(post("/api/accounts/seniors/link"), java.util.Map.of("code", p.get("linkCode").asText()))).andExpect(status().isOk()));
        String st = linked.get("token").asText();
        mvc.perform(get("/api/senior/" + sid + "/consent").header("Authorization", bearer(st))).andExpect(status().isOk());
        mvc.perform(get("/api/senior/1/consent").header("Authorization", bearer(st))).andExpect(status().isForbidden());
        // 부모님 토큰으로 자녀 화면(돈)은 못 본다, 자녀 토큰으로 부모님 동의를 바꾸지 못한다
        mvc.perform(get("/api/guardian/parents/" + sid + "/incident").header("Authorization", bearer(st))).andExpect(status().isForbidden());
        mvc.perform(js(put("/api/senior/" + sid + "/consent"), java.util.Map.of("insurance", true)).header("Authorization", bearer(t))).andExpect(status().isForbidden());

        // 로그아웃하면 토큰이 죽는다
        mvc.perform(post("/api/auth/logout").header("Authorization", bearer(t))).andExpect(status().isOk());
        mvc.perform(get("/api/guardian/parents/" + sid + "/status").header("Authorization", bearer(t))).andExpect(status().isUnauthorized());
    }

    @Test
    void 시연_번호로_들어오면_시연_가구_자녀이고_남의_이름으로는_못_한다() throws Exception {
        String t = login("010-0000-0101");
        assertThat(body(mvc.perform(get("/api/auth/me").header("Authorization", bearer(t)))).get("guardianId").asLong()).isEqualTo(101);
        mvc.perform(get("/api/guardian/parents/1/status").header("Authorization", bearer(t))).andExpect(status().isOk());
        mvc.perform(post("/api/ops/incidents/reset").header("X-Ops-Key", "k-ops")).andExpect(status().isOk());
        mvc.perform(js(post("/api/guardian/parents/1/incidents"), java.util.Map.of("guardianId", 102, "type", "FRACTURE")).header("Authorization", bearer(t))).andExpect(status().isForbidden());
        JsonNode inc = body(mvc.perform(js(post("/api/guardian/parents/1/incidents"), java.util.Map.of("guardianId", 101, "type", "FRACTURE")).header("Authorization", bearer(t))).andExpect(status().isOk()));
        long id = inc.get("incidentId").asLong();
        mvc.perform(get("/api/guardian/incidents/" + id).header("Authorization", bearer(t))).andExpect(status().isOk());
        String other = login("010-8888-0000");
        mvc.perform(get("/api/guardian/incidents/" + id).header("Authorization", bearer(other))).andExpect(status().isForbidden());
        mvc.perform(get("/api/guardian/incidents/999999").header("Authorization", bearer(t))).andExpect(status().isNotFound());
    }

    @Test
    void 번호를_여러_번_틀리면_막힌다() throws Exception {
        String phone = "010-4444-1111";
        String code = body(mvc.perform(js(post("/api/auth/code"), java.util.Map.of("phone", phone)))).get("devCode").asText();
        String wrong = code.equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 5; i++)
            mvc.perform(js(post("/api/auth/verify"), java.util.Map.of("phone", phone, "code", wrong))).andExpect(status().isUnauthorized());
        mvc.perform(js(post("/api/auth/verify"), java.util.Map.of("phone", phone, "code", code))).andExpect(status().isTooManyRequests());
        mvc.perform(js(post("/api/auth/code"), java.util.Map.of("phone", "12"))).andExpect(status().isBadRequest());
    }

    @Test
    void 연결_번호를_마구_넣으면_막힌다() throws Exception {
        int last = 0;
        for (int i = 0; i < 12; i++)
            last = mvc.perform(js(post("/api/accounts/seniors/link"), java.util.Map.of("code", String.format("%04d", 9000 + i))).with(r -> { r.setRemoteAddr("10.9.9.9"); return r; }))
                    .andReturn().getResponse().getStatus();
        assertThat(last).isEqualTo(429);
    }
}
