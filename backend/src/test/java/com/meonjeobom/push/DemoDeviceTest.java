package com.meonjeobom.push;

import com.meonjeobom.incident.IncidentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 앱이 아직 로그인 토큰을 쓰지 않는 시연(auth.required=false): 기기 토큰을 자녀 번호와 함께 등록하고,
 * 안부전화 에이전트가 사고를 열면 그 기기로 '119 먼저' 푸시가 간다.
 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true",
        "spring.datasource.url=jdbc:h2:mem:demodevice;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"})
@AutoConfigureMockMvc
@DirtiesContext
class DemoDeviceTest {
    static final List<Map.Entry<List<String>, PushSender.Push>> SENT = new CopyOnWriteArrayList<>();

    @TestConfiguration
    static class Fakes {
        @Bean @Primary PushSender fakePush() {
            return new PushSender() {
                public boolean enabled() { return true; }
                public List<String> send(List<String> tokens, Push p) { SENT.add(Map.entry(tokens, p)); return List.of(); }
            };
        }
    }

    @Autowired MockMvc mvc;
    @Autowired Devices devices;
    @Autowired IncidentService incidents;

    @BeforeEach
    void clean() { incidents.reset(); SENT.clear(); }

    @Test
    void 로그인_없이_자녀_번호로_기기를_등록한다() throws Exception {
        mvc.perform(put("/api/auth/device").contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"tok-101\",\"guardianId\":101}"))
                .andExpect(status().isOk());
        assertThat(devices.of("GUARDIAN", List.of(101L))).contains("tok-101");
        devices.save("tok-101", "GUARDIAN", 101); // 같은 기기가 두 번 등록해도 오류 없이 한 줄
        assertThat(devices.of("GUARDIAN", List.of(101L))).containsOnlyOnce("tok-101");
        mvc.perform(put("/api/auth/device").contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"tok-x\"}"))
                .andExpect(status().isUnauthorized());   // 누구 기기인지 모르면 받지 않는다
        mvc.perform(put("/api/auth/device").contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"tok-y\",\"guardianId\":999}"))
                .andExpect(status().isBadRequest());     // 없는 자녀 번호
    }

    @Test
    void 안부전화_에이전트가_열면_119_먼저_푸시() throws Exception {
        mvc.perform(put("/api/auth/device").contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"tok-102\",\"guardianId\":102}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/ops/demo/call").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"머리가 깨질 듯 아프고 어지러워. 아침엔 토했어. 뒷목도 너무 뻐근하네.\"}")).andExpect(status().isOk());
        // 다른 테스트가 남긴 조율 푸시가 늦게 섞일 수 있어 '응급 신호'를 골라 본다
        java.util.function.Predicate<Map.Entry<List<String>, PushSender.Push>> sos = e -> e.getKey().contains("tok-102") && e.getValue().title().contains("응급 신호");
        for (int i = 0; i < 50 && SENT.stream().noneMatch(sos); i++) Thread.sleep(100);
        PushSender.Push p = SENT.stream().filter(sos).findFirst().orElseThrow().getValue();
        assertThat(p.title()).contains("응급 신호");
        assertThat(p.body()).contains("119").doesNotContain("뒷목");   // 증상은 잠금 화면에 안 띄운다
    }

    @Test
    void 개발자_도구에서_등록된_기기_수가_보인다() throws Exception {
        mvc.perform(put("/api/auth/device").contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"tok-103\",\"guardianId\":103}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/ops/status")).andExpect(jsonPath("$.pushDevices").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));
        mvc.perform(post("/api/ops/demo/call").contentType(MediaType.APPLICATION_JSON)
                .content("{\"text\":\"머리가 깨질 듯 아프고 어지러워. 아침엔 토했어. 뒷목도 너무 뻐근하네.\"}")).andExpect(status().isOk());
        mvc.perform(get("/api/ops/pushes")).andExpect(jsonPath("$[0].devices").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));
    }
}
