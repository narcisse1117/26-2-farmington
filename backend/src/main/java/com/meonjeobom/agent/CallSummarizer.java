package com.meonjeobom.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.external.VoiceCallPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 안부전화 대화 기록을 자녀 앱의 항목 표(기상·컨디션·식사·약·난방·내일 계획)로 정리한다. Google Gemini API 사용.
 * 키(.env 의 GEMINI_API_KEY)가 없거나 실패하면 null → 통화사 기본 요약을 쓴다.
 * 무료 키는 입력이 서비스 개선에 쓰일 수 있으므로 시연용 통화에만 쓴다.
 */
@Component
public class CallSummarizer {

    private static final Logger log = LoggerFactory.getLogger(CallSummarizer.class);
    private static final String NOT_ASKED = "확인 안 함";
    private static final String API = "https://generativelanguage.googleapis.com/v1beta/models/";

    private static final String SYSTEM = """
            너는 혼자 사시는 어르신께 건 AI 안부전화의 대화 기록을 읽고, 자녀가 휴대폰에서 한눈에 볼 표를 채운다.

            규칙:
            - '부모님'이 실제로 말한 내용만 쓴다. 추측하거나 AI가 한 말을 부모님 말로 바꾸지 않는다.
            - 각 칸은 15자 안쪽의 짧은 말로 쓴다. 예: "좋음", "무릎이 조금 아픔", "오전 7시쯤", "아침·점심 드심", "혈압약 드심", "보일러 켜짐", "오전에 경로당".
            - 대화에서 다루지 않았거나 대답이 불분명하면 정확히 "확인 안 함"이라고 쓴다.
            - concerns에는 자녀가 알아야 할 걱정되는 말(통증, 넘어짐, 어지러움, 끼니 거름, 약 안 드심, 집이 추움 등)을 짧은 문장으로 넣는다. 없으면 빈 배열.
            - oneLine은 자녀에게 보여 줄 한 문장 요약이다. 부드러운 존댓말로 쓴다.
            """;

    /** 표 칸: JSON 이름 → 앱에 보일 이름 (이 순서대로 보여 준다) */
    private static final Map<String, String> FIELDS = new LinkedHashMap<>();
    static {
        FIELDS.put("wake", "기상");
        FIELDS.put("condition", "컨디션");
        FIELDS.put("meal", "식사");
        FIELDS.put("medicine", "약");
        FIELDS.put("heating", "난방");
        FIELDS.put("tomorrow", "내일 계획");
    }

    public record CheckSummary(List<CheckAgent.CallView.Item> items, List<String> concerns, String oneLine) {}

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper json;
    private final String apiKey;
    private final String model;

    public CallSummarizer(ObjectMapper json,
                          @Value("${gemini.api-key:}") String apiKey,
                          @Value("${gemini.model:gemini-3.5-flash}") String model) {
        this.json = json;
        this.apiKey = apiKey;
        this.model = model;
    }

    public boolean ready() {
        return !apiKey.isBlank();
    }

    /**
     * 범용: 시스템 안내 + 입력 → JSON 응답 글자 그대로. 실패하면 null. (말벗 봄이가 쓴다)
     * Spring AI 클라이언트가 새 형식 키(AQ.)를 거절해서, 같은 REST 호출을 쓴다.
     */
    public String generateJson(String system, String user, Duration timeout) { return generateJson(model, system, user, timeout); }

    /** 모델을 골라 부른다 (대화는 빠른 flash-lite) */
    public String generateJson(String model, String system, String user, Duration timeout) {
        if (!ready()) return null;
        try {
            Map<String, Object> body = Map.of(
                    "systemInstruction", Map.of("parts", List.of(Map.of("text", system))),
                    "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", user)))),
                    // 대화는 빨리 답해야 해서 생각을 줄인다 (기본은 30초 가까이 걸릴 때가 있음). 3.x 모델만 이 칸을 받는다
                    "generationConfig", model.startsWith("gemini-3")
                            ? Map.of("responseMimeType", "application/json", "thinkingConfig", Map.of("thinkingLevel", "low"))
                            : Map.of("responseMimeType", "application/json"));
            HttpRequest req = HttpRequest.newBuilder(URI.create(API + model + ":generateContent"))
                    .timeout(timeout)
                    .header("x-goog-api-key", apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) {
                log.warn("Gemini 실패({}): {}", res.statusCode(), res.body().length() > 300 ? res.body().substring(0, 300) : res.body());
                return null;
            }
            return json.readTree(res.body()).at("/candidates/0/content/parts/0/text").asText(null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            log.warn("Gemini 실패: {}", e.getMessage());
            return null;
        }
    }

    /** lines: AI / 부모님 대화 기록 */
    public CheckSummary summarize(List<CheckAgent.CallView.Line> lines) {
        return summarize(lines, VoiceCallPort.Script.NORMAL);
    }

    /** 폭염 대본이면 '난방' 칸을 '더위 대비'(에어컨·선풍기·물)로 채운다 */
    public CheckSummary summarize(List<CheckAgent.CallView.Line> lines, VoiceCallPort.Script script) {
        if (!ready() || lines.isEmpty()) return null;
        String context = switch (script) {
            case NORMAL -> "";
            case COLD -> "<상황>오늘 서울에 한파특보가 내려졌다. 난방 칸이 가장 중요하다.</상황>\n";
            case HEAT -> "<상황>오늘 서울에 폭염특보가 내려졌다. heating 칸에는 난방 대신 에어컨·선풍기 사용과 물 드신 것을 쓴다.</상황>\n";
        };
        String transcript = lines.stream().map(l -> l.who() + ": " + l.text()).collect(Collectors.joining("\n"));
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(API + model + ":generateContent"))
                    .timeout(Duration.ofSeconds(60))
                    .header("x-goog-api-key", apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body(context, transcript))))
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) {
                log.warn("통화 요약 실패({}), 통화사 기본 요약을 씁니다: {}", res.statusCode(), res.body());
                return null;
            }
            String text = json.readTree(res.body()).at("/candidates/0/content/parts/0/text").asText("");
            return parse(json.readTree(text), script);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            log.warn("통화 요약 실패, 통화사 기본 요약을 씁니다: {}", e.getMessage());
            return null;
        }
    }

    private Map<String, Object> body(String context, String transcript) {
        Map<String, Object> props = new LinkedHashMap<>();
        FIELDS.forEach((k, label) -> props.put(k, Map.of("type", "STRING", "description", label)));
        props.put("concerns", Map.of("type", "ARRAY", "items", Map.of("type", "STRING")));
        props.put("oneLine", Map.of("type", "STRING"));
        List<String> required = new ArrayList<>(props.keySet());

        return Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", SYSTEM))),
                "contents", List.of(Map.of("role", "user",
                        "parts", List.of(Map.of("text", context + "<대화기록>\n" + transcript + "\n</대화기록>")))),
                "generationConfig", Map.of(
                        "responseMimeType", "application/json",
                        "responseSchema", Map.of(
                                "type", "OBJECT",
                                "properties", props,
                                "required", required,
                                "propertyOrdering", required)));
    }

    private CheckSummary parse(JsonNode r, VoiceCallPort.Script script) {
        List<CheckAgent.CallView.Item> items = new ArrayList<>();
        FIELDS.forEach((k, label) -> {
            String v = r.path(k).asText("").trim();
            String shown = "heating".equals(k) && script == VoiceCallPort.Script.HEAT ? "더위 대비" : label;
            items.add(new CheckAgent.CallView.Item(shown, v.isEmpty() ? NOT_ASKED : v));
        });
        List<String> concerns = new ArrayList<>();
        r.path("concerns").forEach(c -> { if (!c.asText().isBlank()) concerns.add(c.asText()); });
        return new CheckSummary(items, concerns, r.path("oneLine").asText(null));
    }
}
