package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.IncidentType;
import com.meonjeobom.incident.Model.RoleCard;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 중재 에이전트의 AI 판단 (가짜 Gemini 서버로):
 * 형제가 사정을 적고 '못 해요' → 규칙으로 먼저 다시 제안 → Gemini 판단을 코드가 검사해 바꾼다. 이름은 Gemini 에 보내지 않는다.
 */
@SpringBootTest(properties = {"care.auto-call=false", "gemini.api-key=test-key", "gemini.model=gemini-3.5-flash"})
@DirtiesContext
class MediatorAITest {
    static final HttpServer server;
    static final AtomicReference<String> mediatorAnswer = new AtomicReference<>();
    static final List<String> prompts = new CopyOnWriteArrayList<>();

    static {
        try { server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0); } catch (IOException e) { throw new RuntimeException(e); }
        server.createContext("/", ex -> {
            String req = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            byte[] out;
            int code;
            if (req.contains("responseMimeType")) { // 중재 판단 (JSON)
                prompts.add(req);
                String text = mediatorAnswer.get().replace("\\", "\\\\").replace("\"", "\\\"");
                out = ("{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"" + text + "\"}]}}]}").getBytes(StandardCharsets.UTF_8);
                code = 200;
            } else { // 설명 문장은 실패시켜 코드 문장을 쓰게
                out = "{\"error\":{\"message\":\"test\"}}".getBytes(StandardCharsets.UTF_8);
                code = 400;
            }
            ex.sendResponseHeaders(code, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("gemini.base-url", () -> "http://127.0.0.1:" + server.getAddress().getPort() + "/");
    }

    @AfterAll
    static void stop() { server.stop(0); }

    @Autowired IncidentService incidents;

    @BeforeEach
    void clean() { incidents.reset(); prompts.clear(); }

    long open() {
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "계단에서 넘어지셨어요", null).incidentId();
        incidents.await(id);
        return id;
    }

    RoleCard waitNote(long id, int index, String startsWith) throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            RoleCard r = incidents.view(id).roles().get(index);
            if (r.note() != null && r.note().startsWith(startsWith)) return r;
            Thread.sleep(100);
        }
        return incidents.view(id).roles().get(index);
    }

    @Test
    void 사정을_읽고_다시_나눈다() throws Exception {
        mediatorAnswer.set("{\"assignTo\":\"G3\",\"giveDecliner\":\"R3\",\"reason\":\"{G2}님은 주말엔 된다고 해서 서류는 {G3}님이, {G2}님은 {R3}을 맡아요\"}");
        long id = open();
        List<RoleCard> roles = incidents.view(id).roles();
        incidents.acceptRole(id, roles.get(0).roleId(), 101);
        incidents.declineRole(id, roles.get(1).roleId(), 102, "평일엔 출장이라 못 가요. 주말 간병은 할 수 있어요");

        RoleCard r2 = waitNote(id, 1, "민수님은");
        assertThat(r2.note()).isEqualTo("민수님은 주말엔 된다고 해서 서류는 민서님이, 민수님은 '이번 주 간병 일정'을 맡아요");
        assertThat(r2.suggested()).isEqualTo(103L);
        assertThat(incidents.view(id).roles().get(2).suggested()).isEqualTo(102L);
        IncidentView v = incidents.view(id);
        assertThat(v.timeline()).anyMatch(t -> t.text().startsWith("AI 판단: 민수님은"));
        assertThat(v.agents()).anyMatch(a -> a.findings().stream().anyMatch(f -> f.text().startsWith("AI 판단")));

        // Gemini 에는 이름 대신 G1·G2 로 보내고, 사정 글은 그대로 보낸다
        assertThat(prompts).hasSize(1);
        assertThat(prompts.get(0)).doesNotContain("김민").contains("G2").contains("주말 간병은 할 수 있어요");
    }

    @Test
    void 못_한다고_한_사람을_고르면_버리고_규칙대로() throws Exception {
        mediatorAnswer.set("{\"assignTo\":\"G2\",\"giveDecliner\":null,\"reason\":\"{G2}님이 맡아요\"}");
        long id = open();
        List<RoleCard> roles = incidents.view(id).roles();
        incidents.declineRole(id, roles.get(1).roleId(), 102, "출장");
        Thread.sleep(800);
        RoleCard r2 = incidents.view(id).roles().get(1);
        assertThat(r2.note()).startsWith("민서님이 맡고"); // 규칙 문장 그대로
        assertThat(r2.suggested()).isNotEqualTo(102L);
        assertThat(incidents.view(id).timeline()).noneMatch(t -> t.text().startsWith("AI 판단"));
    }

    @Test
    void 없던_숫자나_모르는_사람이면_버린다() throws Exception {
        mediatorAnswer.set("{\"assignTo\":\"G3\",\"giveDecliner\":null,\"reason\":\"{G7}님이 3일 안에 맡아요\"}");
        long id = open();
        incidents.declineRole(id, incidents.view(id).roles().get(1).roleId(), 102, "출장");
        Thread.sleep(800);
        assertThat(incidents.view(id).roles().get(1).note()).startsWith("민서님이 맡고");
    }
}
