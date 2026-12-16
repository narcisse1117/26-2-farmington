package com.meonjeobom.security;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** OPS_KEY 가 있으면 관제 API(사고 목록·초기화·시연 재생·가짜 통화 결과·당번)는 키 없이 못 쓴다 */
@SpringBootTest(properties = {"ops.key=test-ops-key", "care.auto-call=false"})
@AutoConfigureMockMvc
class OpsLockTest {
    @Autowired MockMvc mvc;

    @Test
    void 키_없이는_관제_API를_못_쓴다() throws Exception {
        mvc.perform(get("/api/ops/incidents")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error").exists());
        mvc.perform(post("/api/ops/incidents/reset")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/ops/demo/replay")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/ops/status")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/calls/1/result").contentType(MediaType.APPLICATION_JSON).content("{\"answered\":false}")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/helper/201/cases/1/accept")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/ops/incidents").header("X-Ops-Key", "틀린키")).andExpect(status().isUnauthorized());
    }

    @Test
    void 키를_헤더로_주면_된다() throws Exception {
        mvc.perform(get("/api/ops/incidents").header("X-Ops-Key", "test-ops-key")).andExpect(status().isOk());
        mvc.perform(get("/api/ops/status").header("X-Ops-Key", "test-ops-key")).andExpect(jsonPath("$.opsLocked").value(true));
    }

    @Test
    void 대시보드는_로그인하면_쿠키로_쓴다() throws Exception {
        mvc.perform(post("/api/ops/login").contentType(MediaType.APPLICATION_JSON).content("{\"key\":\"틀린키\"}")).andExpect(status().isUnauthorized());
        Cookie c = mvc.perform(post("/api/ops/login").contentType(MediaType.APPLICATION_JSON).content("{\"key\":\"test-ops-key\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getCookie("ops");
        assertThat(c).isNotNull();
        assertThat(c.isHttpOnly()).isTrue();
        assertThat(c.getValue()).doesNotContain("test-ops-key");
        mvc.perform(get("/api/ops/incidents").cookie(c)).andExpect(status().isOk());
        mvc.perform(post("/api/ops/logout").cookie(c)).andExpect(cookie().maxAge("ops", 0));
    }

    @Test
    void 화면과_앱_API는_그대로_열려_있다() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk());
        mvc.perform(get("/api/guardian/parents/1/calls")).andExpect(status().isOk());
    }
}
