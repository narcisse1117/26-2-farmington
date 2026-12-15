package com.meonjeobom;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SmokeTest {
    @Autowired MockMvc mvc;

    @Test
    void 서버가_뜨고_기본_API가_응답한다() throws Exception {
        mvc.perform(post("/api/senior/1/sos")).andExpect(status().isOk());
        mvc.perform(get("/api/guardian/parents/1/status")).andExpect(status().isOk());
        mvc.perform(get("/api/guardian/parents/1/calls")).andExpect(status().isOk()); // 전화는 걸지 않는다
        mvc.perform(get("/api/ops/households")).andExpect(status().isOk());
    }
}
