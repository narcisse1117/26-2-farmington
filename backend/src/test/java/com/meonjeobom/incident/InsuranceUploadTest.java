package com.meonjeobom.incident;

import com.meonjeobom.incident.data.Profiles;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 보험 캡처 → (가짜) Gemini 가 읽음 → 코드가 개인정보를 지우고 태그·실손 세대를 붙여 등록 */
@SpringBootTest(properties = {"care.auto-call=false", "gemini.api-key=test-key"})
@AutoConfigureMockMvc
@DirtiesContext
class InsuranceUploadTest {
    static final HttpServer server;
    static final List<String> requests = new CopyOnWriteArrayList<>();
    static final String ANSWER = """
            {"policies":[
             {"insurer":"삼성화재","product":"무배당 삼성화재 다이렉트 실손의료비보험(2207.2) 증권번호 1234-5678-9012","kind":"SILSON",
              "periodFrom":"2023-02-06","periodTo":"2028-02-06","coverageCount":2,"coverages":[{"name":"질병 입원","amount":0,"unit":"ONCE"}]},
             {"insurer":"삼성화재","product":"무배당 삼성화재 다이렉트 비갱신 건강보험(2306.13)","kind":"FIXED","periodFrom":"2023-07-01","periodTo":"2043-07-01",
              "coverageCount":79,"coverages":[
                {"name":"질병 입원 간병인 사용일당(1일이상)(요양병원 제외)","amount":20000,"unit":"DAY"},
                {"name":"질병 입원 간병인 사용일당(1일이상)(요양병원 제외)","amount":20000,"unit":"DAY"},
                {"name":"홍길동 800101-1234567","amount":100,"unit":"ONCE"}]}]}
            """;

    static {
        try { server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0); } catch (IOException e) { throw new RuntimeException(e); }
        server.createContext("/", ex -> {
            String req = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(req);
            String text = ANSWER.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
            byte[] out = ("{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"" + text + "\"}]}}]}").getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) { r.add("gemini.base-url", () -> "http://127.0.0.1:" + server.getAddress().getPort() + "/"); }

    @AfterAll
    static void stop() { server.stop(0); }

    @Autowired MockMvc mvc;
    @Autowired Profiles profiles;

    @BeforeEach
    void clean() { profiles.resetDemo(); requests.clear(); }

    @Test
    void 캡처를_읽어_보험을_등록한다() throws Exception {
        var img = new MockMultipartFile("images", "capture.png", "image/png", new byte[]{(byte) 0x89, 'P', 'N', 'G', 1, 2, 3});
        String body = mvc.perform(multipart("/api/senior/1/insurance/images").file(img)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).contains("실손의료비보험(2207.2)").contains("\"version\":\"2207.2\"").contains("\"silsonGeneration\":4")
                .contains("CARE_DAY").contains("EXCLUDE_NURSING_HOSPITAL").contains("\"coverageCount\":79");
        // 개인정보처럼 보이는 숫자는 지운다, 같은 담보는 한 번만
        assertThat(body).doesNotContain("1234-5678-9012").doesNotContain("800101").doesNotContain("홍길동");
        assertThat(profiles.policies(1).get(1).coverages()).hasSize(1);
        // Gemini 에는 이미지(inline_data)와 안내문만 간다
        assertThat(requests).hasSize(1);
        assertThat(requests.get(0)).contains("inline_data").contains("image/png");
    }

    @Test
    void 보험_동의가_없으면_올리지_못한다() throws Exception {
        mvc.perform(put("/api/senior/1/consent").contentType(MediaType.APPLICATION_JSON).content("{\"insurance\":false}")).andExpect(status().isOk());
        var img = new MockMultipartFile("images", "capture.png", "image/png", new byte[]{1});
        mvc.perform(multipart("/api/senior/1/insurance/images").file(img)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("어머님이 보험 공유에 동의하지 않으셨어요"));
        assertThat(requests).isEmpty();
    }

    @Test
    void 이미지가_아니면_거절() throws Exception {
        var txt = new MockMultipartFile("images", "a.txt", "text/plain", "hello".getBytes());
        mvc.perform(multipart("/api/senior/1/insurance/images").file(txt)).andExpect(status().isBadRequest());
        assertThat(requests).isEmpty();
    }
}
