package com.meonjeobom.incident;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.incident.Model.AgentKind;
import com.meonjeobom.incident.Model.Finding;
import com.meonjeobom.incident.llm.Explainer;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** Gemini REST 호출: 생각 조각은 건너뛰고, 실패·없던 숫자면 코드 문장을 쓴다 (가짜 Gemini 서버로) */
class ExplainerHttpTest {
    HttpServer server;
    final AtomicReference<String> reply = new AtomicReference<>();
    final AtomicReference<Integer> code = new AtomicReference<>(200);
    final AtomicReference<String> keyHeader = new AtomicReference<>();

    Explainer start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            keyHeader.set(ex.getRequestHeaders().getFirst("x-goog-api-key"));
            byte[] b = reply.get().getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(code.get(), b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.start();
        return new Explainer(new ObjectMapper(), "test-key", "gemini-3.5-flash", false, true,
                "http://127.0.0.1:" + server.getAddress().getPort() + "/");
    }

    @AfterEach
    void stop() { if (server != null) server.stop(0); }

    static String answer(String text) {
        return "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"생각 중\",\"thought\":true},{\"text\":\"" + text + "\",\"thoughtSignature\":\"x\"}]}}]}";
    }

    @Test
    void 답_글자만_쓰고_키는_헤더로_보낸다() throws Exception {
        Explainer e = start();
        reply.set(answer("보험과 지원을 빼면 실부담은 180만원이에요"));
        String out = e.polish(null, AgentKind.COST, "예상 420만원 · 보험 210만원 · 지원 30만원 · 실부담 180만원", List.<Finding>of());
        assertThat(out).isEqualTo("보험과 지원을 빼면 실부담은 180만원이에요");
        assertThat(keyHeader.get()).isEqualTo("test-key");
    }

    @Test
    void 없던_숫자가_섞이면_코드_문장() throws Exception {
        Explainer e = start();
        reply.set(answer("실부담은 약 150만원이에요"));
        assertThat(e.polish(null, AgentKind.COST, "실부담 180만원", List.of())).isEqualTo("실부담 180만원");
    }

    @Test
    void 실패하면_코드_문장() throws Exception {
        Explainer e = start();
        code.set(400);
        reply.set("{\"error\":{\"message\":\"bad\"}}");
        assertThat(e.polish(null, AgentKind.CARE, "가까운 응급실 3곳", List.of())).isEqualTo("가까운 응급실 3곳");
    }
}
