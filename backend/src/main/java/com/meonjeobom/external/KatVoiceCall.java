package com.meonjeobom.external;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 한국AI통신(koreaaitel.com) 관리형 AI 에이전트로 안부전화를 건다.
 * 문서: https://koreaaitel.com/docs/  ·  설정은 저장소 루트 .env 의 KAT_* 값.
 * 대화 기록·요약은 콘솔 부가서비스(통화 녹음·받아쓰기·요약)가 켜져 있어야 생긴다.
 */
@Component
public class KatVoiceCall implements VoiceCallPort {

    private static final String BASE = "https://api.koreaaitel.com/v1/accounts/";

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper json;
    private final String apiKey;
    private final String accountId;
    private final String agentId;
    private final String fromNumber;
    private final String coldAgentId;
    private final String heatAgentId;

    public KatVoiceCall(ObjectMapper json,
                        @Value("${kat.api-key:}") String apiKey,
                        @Value("${kat.account-id:}") String accountId,
                        @Value("${kat.agent-id:}") String agentId,
                        @Value("${kat.from-number:}") String fromNumber,
                        @Value("${kat.agent-id-cold:}") String coldAgentId,
                        @Value("${kat.agent-id-heat:}") String heatAgentId) {
        this.json = json;
        this.apiKey = apiKey;
        this.accountId = accountId;
        this.agentId = agentId;
        this.fromNumber = fromNumber;
        this.coldAgentId = coldAgentId;
        this.heatAgentId = heatAgentId;
    }

    @Override
    public boolean ready() {
        return !apiKey.isBlank() && !accountId.isBlank() && !agentId.isBlank() && !fromNumber.isBlank();
    }

    @Override
    public String startCall(String to) {
        return startCall(to, Script.NORMAL);
    }

    /** 한파·폭염 에이전트가 설정에 없으면 평소 에이전트로 건다 */
    @Override
    public String startCall(String to, Script script) { return startCall(to, script, null); }

    /**
     * instruction: 이 통화에만 붙는 안내 (말벗 대화·지난 통화에서 이어 물어볼 것). 저장된 에이전트 프롬프트 뒤에 붙는다.
     * 통화사가 CallContext 를 거절(400)하면 안내 없이 다시 건다 (400이면 전화는 걸리지 않은 상태).
     */
    @Override
    public String startCall(String to, Script script, String instruction) {
        String agent = switch (script) {
            case COLD -> coldAgentId.isBlank() ? agentId : coldAgentId;
            case HEAT -> heatAgentId.isBlank() ? agentId : heatAgentId;
            case NORMAL -> agentId;
        };
        Map<String, Object> body = new java.util.LinkedHashMap<>(Map.of(
                "To", to,
                "From", fromNumber,
                "AgentId", agent,
                "Timeout", 30,    // 벨 30초 뒤 안 받으면 no-answer
                "Record", true)); // 녹음이 있어야 받아쓰기·요약이 생긴다
        if (instruction != null && !instruction.isBlank()) {
            String text = instruction.length() > 3900 ? instruction.substring(0, 3900) : instruction; // 통화사 한도 4,000자
            body.put("CallContext", Map.of("Instruction", text));
            try {
                return post(body);
            } catch (IllegalStateException e) {
                if (!String.valueOf(e.getMessage()).contains("응답 400")) throw e;
                body.remove("CallContext");
            }
        }
        return post(body);
    }

    private String post(Map<String, Object> body) {
        HttpRequest req = request("/calls")
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .POST(HttpRequest.BodyPublishers.ofString(write(body)))
                .build();
        JsonNode res = send(req, true);
        return res.path("callId").asText();
    }

    @Override
    public CallResult fetch(String callId) {
        JsonNode call = send(request("/calls/" + callId).GET().build(), true);
        String status = call.path("status").asText("unknown");
        Integer duration = call.hasNonNull("duration") ? call.get("duration").asInt() : null;
        String hangup = call.path("hangupCause").asText(null);

        List<Line> transcript = null;
        Summary summary = null;
        if ("completed".equals(status)) {
            transcript = transcript(callId);
            summary = summary(callId);
        }
        return new CallResult(callId, status, duration, hangup, transcript, summary);
    }

    private List<Line> transcript(String callId) {
        JsonNode t = send(request("/calls/" + callId + "/transcript").GET().build(), false);
        if (t == null || !"completed".equals(t.path("status").asText())) return null;
        List<Line> lines = new ArrayList<>();
        for (JsonNode s : t.path("segments")) {
            lines.add(new Line(s.path("speaker").asText(), s.path("text").asText()));
        }
        return lines;
    }

    private Summary summary(String callId) {
        JsonNode s = send(request("/calls/" + callId + "/summary").GET().build(), false);
        if (s == null || !"completed".equals(s.path("status").asText())) return null;
        JsonNode r = s.path("resultJson");
        if (r.isTextual()) r = read(r.asText()); // 문자열로 올 때도 있다
        List<String> followUps = new ArrayList<>();
        r.path("followUps").forEach(f -> followUps.add(f.asText()));
        return new Summary(r.path("coreSummary").asText(""), followUps, r.path("sentiment").asText(""));
    }

    // ---- HTTP ----

    private HttpRequest.Builder request(String path) {
        if (!ready()) throw new IllegalStateException("한국AI통신 설정(.env 의 KAT_*)이 비어 있습니다");
        return HttpRequest.newBuilder(URI.create(BASE + accountId + path))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + apiKey);
    }

    /** required=false면 2xx가 아닐 때 null (아직 준비 안 된 기록·요약) */
    private JsonNode send(HttpRequest req, boolean required) {
        try {
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 == 2) return read(res.body());
            if (!required) return null;
            throw new IllegalStateException("한국AI통신 응답 " + res.statusCode() + ": " + res.body());
        } catch (IOException e) {
            if (!required) return null;
            throw new IllegalStateException("한국AI통신 연결 실패: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("한국AI통신 요청이 중단됨", e);
        }
    }

    private JsonNode read(String s) {
        try { return json.readTree(s); } catch (IOException e) { throw new IllegalStateException(e); }
    }

    private String write(Object o) {
        try { return json.writeValueAsString(o); } catch (IOException e) { throw new IllegalStateException(e); }
    }
}
