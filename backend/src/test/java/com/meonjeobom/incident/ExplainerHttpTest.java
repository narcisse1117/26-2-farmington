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
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** Gemini REST 호출: 생각 조각은 건너뛰고, 실패·없던 숫자면 코드 문장을 쓴다 (가짜 Gemini 서버로) */
class ExplainerHttpTest {
    HttpServer server;
    final AtomicReference<String> reply = new AtomicReference<>();
    final AtomicReference<Integer> code = new AtomicReference<>(200);
    final AtomicReference<String> keyHeader = new AtomicReference<>();
    final AtomicInteger inFlight = new AtomicInteger(), peak = new AtomicInteger(), calls = new AtomicInteger();
    final AtomicReference<Integer> delayMs = new AtomicReference<>(0);

    Explainer start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newFixedThreadPool(10));
        server.createContext("/", ex -> {
            int now = inFlight.incrementAndGet();
            peak.accumulateAndGet(now, Math::max);
            calls.incrementAndGet();
            try { Thread.sleep(delayMs.get()); } catch (InterruptedException ignored) { }
            inFlight.decrementAndGet();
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

    @Test
    void 한꺼번에_몰려도_동시에는_두_개까지만_보낸다() throws Exception {
        Explainer e = start();
        delayMs.set(150);
        reply.set(answer("가까운 응급실을 찾았어요"));
        var pool = Executors.newFixedThreadPool(8);
        List<java.util.concurrent.Future<String>> outs = new java.util.ArrayList<>();
        for (int i = 0; i < 8; i++) outs.add(pool.submit(() -> e.polish(null, AgentKind.CARE, "가까운 응급실", List.<Finding>of())));
        for (var f : outs) assertThat(f.get()).isEqualTo("가까운 응급실을 찾았어요");
        pool.shutdown();
        assertThat(calls.get()).isEqualTo(8);
        assertThat(peak.get()).isLessThanOrEqualTo(2);
    }

    @Test
    void 줄이_너무_길면_기다리지_않고_코드_문장() throws Exception {
        Explainer e = start();
        e.limit(1, 100); // 한 개씩, 0.1초까지만 기다림
        delayMs.set(600);
        reply.set(answer("다듬은 문장이에요"));
        var pool = Executors.newFixedThreadPool(2);
        var first = pool.submit(() -> e.polish(null, AgentKind.CARE, "첫 문장", List.<Finding>of()));
        Thread.sleep(100);
        var second = pool.submit(() -> e.polish(null, AgentKind.CARE, "둘째 문장", List.<Finding>of()));
        assertThat(second.get()).isEqualTo("둘째 문장");
        assertThat(first.get()).isEqualTo("다듬은 문장이에요");
        pool.shutdown();
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void 한도_초과면_쉬는_동안_다시_부르지_않는다() throws Exception {
        Explainer e = start();
        code.set(429);
        reply.set("{\"error\":{\"message\":\"quota\"}}");
        for (int i = 0; i < 3; i++) assertThat(e.polish(null, AgentKind.CARE, "가까운 응급실", List.of())).isEqualTo("가까운 응급실");
        assertThat(calls.get()).isEqualTo(1);
        assertThat(e.available()).isFalse();
    }

    @Test
    void 같은_질문은_다시_보내지_않는다_시연을_여러_번_돌려도_토큰이_안_든다() throws Exception {
        Explainer e = start();
        reply.set(answer("가까운 응급실 3곳을 찾았어요"));
        String a = e.ask("같은 질문");
        String b = e.ask("같은 질문");
        assertThat(a).isEqualTo(b);
        assertThat(calls.get()).isEqualTo(1);
        e.ask("다른 질문");
        assertThat(calls.get()).isEqualTo(2);
        assertThat(e.stats()).containsEntry("calls", 2L).containsEntry("cached", 1L);
    }

    @Test
    void 문장_다듬기를_끄면_Gemini를_부르지_않는다() throws Exception {
        Explainer e = start();
        e.polishOn(false);
        reply.set(answer("다듬은 문장"));
        assertThat(e.polish(null, AgentKind.CARE, "응급실 3곳을 찾았어요", List.<Finding>of())).isEqualTo("응급실 3곳을 찾았어요");
        assertThat(calls.get()).isZero();
    }

    @Test
    void 도구_고르기는_후보와_이유만_JSON으로_받는다() throws Exception {
        Explainer e = start();
        reply.set(answer("{\\\"tools\\\":[{\\\"name\\\":\\\"durElderly\\\",\\\"why\\\":\\\"약을 드셔서\\\"}]}"));
        var picks = new com.meonjeobom.incident.llm.ToolPickerAI(e).pick(PlaybookRunnerTest.incident(Model.IncidentType.FRACTURE), AgentKind.PREVENT,
                List.of("homeHazards", "durElderly"));
        assertThat(picks).extracting(p -> p.tool() + "|" + p.why()).containsExactly("durElderly|약을 드셔서");
        code.set(500);
        assertThat(new com.meonjeobom.incident.llm.ToolPickerAI(e).pick(PlaybookRunnerTest.incident(Model.IncidentType.ACUTE), AgentKind.PREVENT, List.of("x"))).isNull();
    }
}
