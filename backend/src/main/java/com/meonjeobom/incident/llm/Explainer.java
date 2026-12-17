package com.meonjeobom.incident.llm;

import com.meonjeobom.incident.Incident;
import com.meonjeobom.incident.Model.AgentKind;
import com.meonjeobom.incident.Model.Finding;
import com.meonjeobom.incident.engine.PlaybookRunner;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Gemini 는 설명 문장만 쓴다. 숫자는 코드가 계산한 것만 쓴다:
 * 답에 원래 없던 숫자가 하나라도 있으면 버리고 코드가 만든 문장(템플릿)을 그대로 쓴다.
 * 키가 없거나 DEMO_MODE 면 부르지 않는다. 이름·전화·주소는 보내지 않는다 (도구 결과 문장만 보낸다).
 */
@Component
public class Explainer implements PlaybookRunner.Polisher {
    private static final Logger log = LoggerFactory.getLogger(Explainer.class);
    private static final Pattern NUMBER = Pattern.compile("\\d[\\d,.]*");

    private static final Duration TIMEOUT = Duration.ofSeconds(12);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper json;
    private final String apiKey;
    private final String model;
    private final String api;
    private final boolean enabled;

    /**
     * Spring AI 클라이언트는 새 형식 키(AQ.)를 거절해서 REST 로 직접 부른다 (CallSummarizer 와 같은 방식).
     */
    public Explainer(ObjectMapper json, @Value("${gemini.api-key:}") String key, @Value("${gemini.model:gemini-3.5-flash}") String model,
                     @Value("${demo.mode:false}") boolean demoMode, @Value("${incident.llm:true}") boolean llmOn,
                     @Value("${gemini.base-url:https://generativelanguage.googleapis.com/v1beta/models/}") String api) {
        this.json = json;
        this.api = api;
        this.apiKey = key;
        this.model = model;
        this.enabled = !key.isBlank() && !demoMode && llmOn;
    }

    public boolean enabled() { return enabled; }

    // ---------- 비용 줄이기 ----------
    /** 같은 질문(같은 프롬프트)은 다시 보내지 않는다: 시연을 여러 번 돌려도, 평가 API를 여러 번 열어도 토큰이 들지 않는다 */
    private final Map<String, String> cache = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>(256, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> e) { return size() > 2000; }
    });
    private final java.util.concurrent.atomic.AtomicLong calls = new java.util.concurrent.atomic.AtomicLong(), cached = new java.util.concurrent.atomic.AtomicLong();
    /** 에이전트 결과 문장 다듬기 (없어도 코드 문장으로 완성됨). GEMINI_POLISH=false 면 끈다 */
    private volatile boolean polishOn = true;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void polishFromConfig(@Value("${gemini.polish:true}") boolean on) { this.polishOn = on; }

    public void polishOn(boolean on) { this.polishOn = on; }

    /** 개발자 도구용: 실제로 보낸 요청 수, 같은 질문이라 안 보낸 수, 문장 다듬기 켜짐 */
    public Map<String, Object> stats() { return Map.of("calls", calls.get(), "cached", cached.get(), "polish", polishOn); }

    @Override
    public String polish(Incident incident, AgentKind agent, String headline, List<Finding> findings) {
        if (!enabled || headline == null || !polishOn) return headline;
        StringBuilder facts = new StringBuilder(headline);
        for (Finding f : findings) facts.append("\n- ").append(f.text());
        if (namesPerson(incident, facts.toString())) return headline; // 가족·어르신 이름이 든 문장은 외부 AI에 보내지 않고 템플릿 그대로
        String answer = ask("너는 어르신 사고 뒤 가족을 돕는 '" + agent.label + "' 담당이다. 아래 사실만 가지고 가족에게 보여 줄 한 문장(60자 이내, 해요체)을 써라. "
                + "숫자는 아래에 있는 것만 그대로 쓰고 새 숫자·새 사실을 만들지 마라. 따옴표 없이 문장만 답하라.\n사실:\n" + facts);
        if (answer == null) return headline;
        String line = answer.strip().replace("\n", " ");
        if (line.isEmpty() || line.length() > 90 || !numbersWithin(line, facts.toString())) return headline;
        return line;
    }

    /** 사실 문장에 어르신이나 가족 이름이 들어 있는지 (이름은 외부 AI로 보내지 않는다) */
    public static boolean namesPerson(Incident incident, String text) {
        if (incident == null || text == null) return false;
        java.util.List<String> names = new java.util.ArrayList<>();
        if (incident.senior != null && incident.senior.name() != null) names.add(incident.senior.name());
        if (incident.family != null) incident.family.forEach(g -> { if (g != null && g.name() != null) names.add(g.name()); });
        for (String n : names) {
            String t = n.strip().split("\\s+")[0]; // "김순자 어머님" → "김순자"
            if (t.length() >= 2 && (text.contains(t) || (t.length() >= 3 && text.contains(t.substring(1))))) return true;
        }
        return false;
    }

    /** 답에 나온 숫자가 전부 원문에 있는지 */
    public static boolean numbersWithin(String answer, String source) {
        Set<String> allowed = new HashSet<>();
        Matcher m = NUMBER.matcher(source);
        while (m.find()) allowed.add(m.group().replace(",", ""));
        Matcher a = NUMBER.matcher(answer);
        while (a.find()) if (!allowed.contains(a.group().replace(",", ""))) return false;
        return true;
    }

    /** 한 번 묻고 답을 받는다. 12초 안에 안 오거나 실패하면 null (실패 이유는 로그에 남긴다) */
    public String ask(String prompt) { return call(prompt, false); }

    /** JSON 으로만 답하게 한다 (중재 에이전트의 판단처럼 코드가 검사할 답). 실패하면 null */
    public String askJson(String prompt) { return call(prompt, true); }

    /** 이미지와 함께 묻고 JSON 으로 받는다 (보험 캡처 읽기). 이미지는 보내기만 하고 어디에도 남기지 않는다 */
    public record Image(String mime, byte[] bytes) {}

    public String askJsonWithImages(String prompt, List<Image> images, Duration timeout) {
        if (!enabled || System.currentTimeMillis() < pausedUntil) return null;
        List<Map<String, Object>> parts = new java.util.ArrayList<>();
        for (Image i : images)
            parts.add(Map.of("inline_data", Map.of("mime_type", i.mime(), "data", java.util.Base64.getEncoder().encodeToString(i.bytes()))));
        parts.add(Map.of("text", prompt));
        return send(parts, true, timeout);
    }

    /** 한도 초과(429)면 잠시 Gemini 를 쉬고 템플릿으로 (같은 실패를 계속 부르지 않게) */
    private volatile long pausedUntil = 0;
    private static final long PAUSE_MS = 10 * 60_000;

    /** 지금 Gemini 를 쓸 수 있는지 (키가 있고 한도 초과로 쉬는 중이 아님) */
    public boolean available() { return enabled && System.currentTimeMillis() >= pausedUntil; }

    private String call(String prompt, boolean jsonOnly) {
        if (!enabled || System.currentTimeMillis() < pausedUntil) return null;
        String key = (jsonOnly ? "J|" : "T|") + model + "|" + prompt;
        String hit = cache.get(key);
        if (hit != null) { cached.incrementAndGet(); return hit; }
        String out = send(List.of(Map.of("text", prompt)), jsonOnly, TIMEOUT);
        if (out != null) cache.put(key, out); // 실패(null)는 담지 않는다: 다음에 다시 시도
        return out;
    }

    /**
     * 사고 하나에 단계 문장이 몇 초 안에 8~10개씩 몰린다 → 동시에 보내는 건 두 개까지만 (분당 한도 보호).
     * 자리를 오래 못 얻으면 기다리지 않고 템플릿 문장으로 둔다.
     */
    private volatile java.util.concurrent.Semaphore slots = new java.util.concurrent.Semaphore(2, true);
    private volatile long maxWaitMs = 20_000;

    /** 동시 요청 수와 최대 대기 시간 (테스트·설정용) */
    public void limit(int concurrent, long waitMs) {
        this.slots = new java.util.concurrent.Semaphore(concurrent, true);
        this.maxWaitMs = waitMs;
    }

    private String send(List<Map<String, Object>> parts, boolean jsonOnly, Duration timeout) {
        var mySlots = slots;
        try {
            if (!mySlots.tryAcquire(maxWaitMs, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                log.info("Gemini 요청이 밀려 이번 문장은 템플릿으로 둡니다");
                return null;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
        try {
            if (System.currentTimeMillis() < pausedUntil) return null; // 기다리는 사이 한도 초과가 났으면 보내지 않음
            return sendNow(parts, jsonOnly, timeout);
        } finally {
            mySlots.release();
        }
    }

    private String sendNow(List<Map<String, Object>> parts, boolean jsonOnly, Duration timeout) {
        calls.incrementAndGet();
        try {
            Map<String, Object> config = new java.util.HashMap<>();
            if (model.startsWith("gemini-3")) config.put("thinkingConfig", Map.of("thinkingLevel", "low")); // 생각을 줄여 빨리 받는다
            if (jsonOnly) config.put("responseMimeType", "application/json");
            Map<String, Object> body = Map.of(
                    "contents", List.of(Map.of("role", "user", "parts", parts)),
                    "generationConfig", config);
            HttpRequest req = HttpRequest.newBuilder(URI.create(api + model + ":generateContent"))
                    .timeout(timeout)
                    .header("x-goog-api-key", apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) {
                String b = res.body();
                if (res.statusCode() == 429) {
                    pausedUntil = System.currentTimeMillis() + PAUSE_MS;
                    log.warn("Gemini 한도 초과(429) → 10분 동안 템플릿 문장만 씁니다. 유료 키(결제)인지 확인하세요");
                    return null;
                }
                log.warn("Gemini 호출 실패({}) → 템플릿 문장 사용: {}", res.statusCode(), b.length() > 300 ? b.substring(0, 300) : b);
                return null;
            }
            // 생각 요약(thought) 조각은 건너뛰고 답 글자만 모은다
            StringBuilder out = new StringBuilder();
            for (var part : json.readTree(res.body()).at("/candidates/0/content/parts")) {
                if (part.path("thought").asBoolean(false)) continue;
                out.append(part.path("text").asText(""));
            }
            return out.isEmpty() ? null : out.toString();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            log.warn("Gemini 호출 실패 → 템플릿 문장 사용: {}", e.toString());
            return null;
        }
    }
}
