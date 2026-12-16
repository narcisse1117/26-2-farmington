package com.meonjeobom.incident;

import com.meonjeobom.incident.Model.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/** 설명 문장은 뒤에서 다듬는다: Gemini 가 느려도 에이전트 단계는 기다리지 않고, 다듬은 문장이 오면 바뀐다 */
@SpringBootTest(properties = {"care.auto-call=false", "gemini.api-key=test-key"})
@DirtiesContext
class PolishLaterTest {
    static final HttpServer server;
    static final String BETTER = "보험과 지원을 빼면 실부담은 180만원이에요";

    static {
        try { server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0); } catch (IOException e) { throw new RuntimeException(e); }
        server.createContext("/", ex -> {
            String req = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String text = req.contains("'비용' 담당") ? BETTER : "x";
            try { Thread.sleep(3000); } catch (InterruptedException ignored) { } // 느린 Gemini (단계마다 기다리면 15초 넘게 걸림)
            byte[] out = ("{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"" + text + "\"}]}}]}").getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(8));
        server.start();
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) { r.add("gemini.base-url", () -> "http://127.0.0.1:" + server.getAddress().getPort() + "/"); }

    @AfterAll
    static void stop() { server.stop(0); }

    @Autowired IncidentService incidents;

    @Test
    void 단계는_먼저_끝나고_문장은_나중에_바뀐다() throws Exception {
        incidents.reset();
        long t0 = System.currentTimeMillis();
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "넘어지셨어요", null).incidentId();
        incidents.await(id);
        long took = System.currentTimeMillis() - t0;
        assertThat(took).isLessThan(9000); // 다섯 단계가 Gemini(3초씩)를 기다렸다면 15초 넘게 걸림
        AgentLane cost = incidents.view(id).agents().stream().filter(a -> a.agent() == AgentKind.COST).findFirst().orElseThrow();
        assertThat(cost.headline()).startsWith("예상 420만원"); // 아직 코드 문장
        for (int i = 0; i < 100 && !BETTER.equals(cost.headline()); i++) {
            Thread.sleep(100);
            cost = incidents.view(id).agents().stream().filter(a -> a.agent() == AgentKind.COST).findFirst().orElseThrow();
        }
        assertThat(cost.headline()).isEqualTo(BETTER);
        assertThat(incidents.view(id).timeline()).anyMatch(t -> t.text().startsWith("예상 420만원")); // 기록은 코드 문장 그대로
    }
}
