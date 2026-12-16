package com.meonjeobom.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 잘못된 값은 500이 아니라 400 + 이유. 서버 속사정(예외 이름·SQL)은 내보내지 않는다. 응답에 보안 헤더 */
@SpringBootTest(properties = {"care.auto-call=false"})
@AutoConfigureMockMvc
class BadInputTest {
    @Autowired MockMvc mvc;

    @Test
    void 잘못된_값은_400과_이유() throws Exception {
        String longName = "가".repeat(80);
        mvc.perform(post("/api/accounts/guardians").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + longName + "\",\"phone\":\"010-1234-0000\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("이름")));
        mvc.perform(post("/api/guardian/parents/1/incidents").contentType(MediaType.APPLICATION_JSON).content("{\"guardianId\":101,\"type\":\"없는종류\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").exists());
        mvc.perform(get("/api/guardian/incidents/abc")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").exists());
        mvc.perform(get("/api/ops/demo/replay")).andExpect(status().isMethodNotAllowed());
        mvc.perform(get("/api/없는길")).andExpect(status().isNotFound());
        mvc.perform(get("/h2-console/")).andExpect(status().isNotFound()); // DB 관리 화면은 꺼져 있다
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/actuator/env")).andExpect(status().isNotFound());
        mvc.perform(post("/api/accounts/guardians").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"김\",\"phone\":\"010-1234-0000\"}")
                        .header("X-Probe", "1"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Exception"))));
    }
}
