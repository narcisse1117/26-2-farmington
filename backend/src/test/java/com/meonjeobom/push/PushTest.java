package com.meonjeobom.push;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 사고가 열리면 연 사람 빼고 가족 기기로 푸시. 금액은 잠금 화면에 안 뜬다. Firebase 전화 인증으로 로그인 */
@SpringBootTest(properties = {"demo.login=true", "ops.key=k", "care.auto-call=false",
        "spring.datasource.url=jdbc:h2:mem:pushtest;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"})
@AutoConfigureMockMvc
@DirtiesContext
class PushTest {
    static final List<Map.Entry<List<String>, PushSender.Push>> SENT = new CopyOnWriteArrayList<>();

    @TestConfiguration
    static class Fakes {
        @Bean @Primary PushSender fakePush() {
            return new PushSender() {
                public boolean enabled() { return true; }
                public List<String> send(List<String> tokens, Push p) {
                    SENT.add(Map.entry(tokens, p));
                    return tokens.contains("dead-token") ? List.of("dead-token") : List.of();
                }
            };
        }

        @Bean @Primary PhoneTokenVerifier fakeVerifier() {
            return new PhoneTokenVerifier() {
                public boolean enabled() { return true; }
                public Optional<String> verifiedPhone(String idToken) { return "good".equals(idToken) ? Optional.of("01012345678") : Optional.empty(); }
            };
        }
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired Devices devices;

    String demoLogin(String phone) throws Exception {
        String r = mvc.perform(post("/api/auth/verify").contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"" + phone + "\",\"code\":\"000000\"}"))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(r).get("token").asText();
    }

    void register(String token, String device) throws Exception {
        mvc.perform(put("/api/auth/device").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + device + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.push").value(true));
    }

    @Test
    void 사고가_열리면_연_사람_빼고_가족에게_간다() throws Exception {
        mvc.perform(post("/api/ops/incidents/reset").header("X-Ops-Key", "k")).andExpect(status().isOk());
        String minji = demoLogin("010-0000-0101"), minsu = demoLogin("010-0000-0102");
        register(minji, "dev-minji");
        register(minsu, "dev-minsu");
        register(minsu, "dead-token");
        SENT.clear();

        String r = mvc.perform(post("/api/guardian/parents/1/incidents").header("Authorization", "Bearer " + minji)
                .contentType(MediaType.APPLICATION_JSON).content("{\"guardianId\":101,\"type\":\"FRACTURE\",\"note\":\"넘어지셨어요\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        long id = json.readTree(r).get("incidentId").asLong();
        for (int i = 0; i < 100 && SENT.stream().noneMatch(e -> e.getValue().title().contains("가족 조율")); i++) Thread.sleep(100);

        var first = SENT.stream().filter(e -> e.getValue().body().contains("사고 대응을 열었어요")).findFirst().orElseThrow();
        assertThat(first.getKey()).contains("dev-minsu").doesNotContain("dev-minji");
        assertThat(first.getValue().data()).containsEntry("incidentId", String.valueOf(id));
        assertThat(first.getValue().tag()).isEqualTo("incident-" + id);
        // 중재(역할 나눔)는 모두에게
        assertThat(SENT.stream().filter(e -> e.getValue().title().contains("가족 조율")).findFirst().orElseThrow().getKey()).contains("dev-minji", "dev-minsu");
        // 비용 에이전트 결과(금액)는 푸시로 안 간다
        assertThat(SENT).noneMatch(e -> e.getValue().body().matches(".*\\d+만원.*"));
        // 앱을 지운 기기 토큰은 지운다
        Thread.sleep(300);
        assertThat(devices.of("GUARDIAN", List.of(102L))).containsExactly("dev-minsu");
    }

    @Test
    void 파이어베이스_전화_인증으로_로그인한다() throws Exception {
        String r = mvc.perform(post("/api/auth/firebase").contentType(MediaType.APPLICATION_JSON).content("{\"idToken\":\"good\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode j = json.readTree(r);
        assertThat(j.get("kind").asText()).isEqualTo("PHONE");
        assertThat(j.get("phone").asText()).isEqualTo("01012345678");
        mvc.perform(post("/api/auth/firebase").contentType(MediaType.APPLICATION_JSON).content("{\"idToken\":\"bad\"}")).andExpect(status().isUnauthorized());
        // 인증 전(PHONE) 토큰으로는 기기 등록이 안 된다
        mvc.perform(put("/api/auth/device").header("Authorization", "Bearer " + j.get("token").asText())
                .contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"x\"}")).andExpect(status().isUnauthorized());
    }
}
