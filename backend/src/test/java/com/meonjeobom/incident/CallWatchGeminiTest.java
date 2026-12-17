package com.meonjeobom.incident;

import com.meonjeobom.incident.calc.RedFlagRules.Level;
import com.meonjeobom.incident.calc.RedFlagRules.Sign;
import com.meonjeobom.incident.data.Profiles;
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
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** Gemini 는 사투리 증상을 근거 구절과 함께 보탠다. 말에 없는 근거는 버리고, 판정은 코드가 한다. 숫자는 가려서 보낸다 */
@SpringBootTest(properties = {"care.auto-call=false", "gemini.api-key=test-key"})
@DirtiesContext
class CallWatchGeminiTest {
    static final HttpServer server;
    static final AtomicReference<String> lastPrompt = new AtomicReference<>("");

    static {
        try { server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0); } catch (IOException e) { throw new RuntimeException(e); }
        server.createContext("/", ex -> {
            String req = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String text = "x";
            if (req.contains("목록에 있는 증상만")) {
                lastPrompt.set(req);
                text = "{\\\"signs\\\":[{\\\"code\\\":\\\"HEADACHE\\\",\\\"quote\\\":\\\"골이 띵하고\\\"},{\\\"code\\\":\\\"VOMIT\\\",\\\"quote\\\":\\\"게웠어\\\"},"
                        + "{\\\"code\\\":\\\"CHEST\\\",\\\"quote\\\":\\\"가슴이 찢어질 듯\\\"}]}";
            }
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

    @Autowired CallWatchAgent watch;
    @Autowired IncidentService incidents;
    @Autowired Profiles profiles;

    @Test
    void 사투리_증상은_AI가_근거와_함께_보태고_판정은_규칙이_한다() {
        incidents.reset();
        profiles.saveConsent(1, null, null, true);
        var heard = watch.hear(1, "골이 띵하고 아침에 게웠어. 목덜미가 땡겨. 아들 번호는 010-1234-5678");
        assertThat(heard.level()).isEqualTo(Level.EMERGENCY);
        assertThat(heard.aiHelped()).isTrue();
        assertThat(heard.signs()).extracting(Sign::code).containsExactlyInAnyOrder("HEADACHE", "VOMIT", "NECK");
        assertThat(incidents.openView(1).orElseThrow().warning().aiSigns()).containsExactlyInAnyOrder("HEADACHE", "VOMIT");
        assertThat(lastPrompt.get()).doesNotContain("1234").contains("###-####-####");
    }

    @Test
    void 평가_문장은_지어낸_문장이라_동의와_상관없이_AI를_쓴다() {
        lastPrompt.set("");
        profiles.saveConsent(1, null, null, false);
        var eval = watch.evaluate(1);
        assertThat(eval.aiUsed()).isTrue();
        assertThat(lastPrompt.get()).isNotEmpty();
        assertThat(incidents.openOf(1)).isEmpty(); // 평가는 사고를 열지 않는다
    }

    @Test
    void 동의하지_않으면_AI에_보내지_않고_낱말_규칙만() {
        incidents.reset();
        lastPrompt.set("");
        profiles.saveConsent(1, null, null, false);
        var heard = watch.hear(1, "골이 띵하고 아침에 게웠어. 목덜미가 땡겨");
        assertThat(lastPrompt.get()).isEmpty();
        assertThat(heard.aiHelped()).isFalse();
        assertThat(heard.level()).isEqualTo(Level.WATCH); // 뒷목만 잡힘
        assertThat(incidents.openOf(1)).isEmpty();
    }
}
