package com.meonjeobom.medication;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** 식약처 DUR 품목정보(DURPrdlstInfoService03) 호출. 품목마다 하루 동안 기억한다. 실패하면 빈 목록 */
@Slf4j
public class DurClient implements DurApi {
    private static final String BASE = "https://apis.data.go.kr/1471000/DURPrdlstInfoService03/";
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final ObjectMapper json;
    private final String key;
    private final Map<String, Map.Entry<Instant, JsonNode>> cache = new ConcurrentHashMap<>();

    public DurClient(ObjectMapper json, String key) {
        this.json = json;
        this.key = key;
    }

    @Override
    public List<Pair> taboo(String itemName) {
        List<Pair> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonNode it : items("getUsjntTabooInfoList03", itemName)) {
            String a = it.path("INGR_KOR_NAME").asText(""), b = it.path("MIXTURE_INGR_KOR_NAME").asText("");
            if (a.isBlank() || b.isBlank() || !seen.add(a + "|" + b)) continue;
            out.add(new Pair(a, b, it.path("PROHBT_CONTENT").asText("")));
        }
        return out;
    }

    @Override
    public List<String> elderly(String itemName) {
        Set<String> out = new LinkedHashSet<>();
        for (JsonNode it : items("getOdsnAtentInfoList03", itemName)) {
            String n = it.path("INGR_NAME").asText("");
            if (!n.isBlank()) out.add(n);
        }
        return List.copyOf(out);
    }

    private Iterable<JsonNode> items(String op, String itemName) {
        String k = op + "|" + itemName;
        var hit = cache.get(k);
        if (hit != null && hit.getKey().isAfter(Instant.now().minus(Duration.ofHours(24)))) return hit.getValue();
        try {
            String url = BASE + op + "?type=json&numOfRows=100&pageNo=1&serviceKey=" + URLEncoder.encode(key, StandardCharsets.UTF_8)
                    + "&itemName=" + URLEncoder.encode(itemName, StandardCharsets.UTF_8);
            HttpResponse<String> res = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(6)).GET().build(), HttpResponse.BodyHandlers.ofString());
            JsonNode items = json.readTree(res.body()).path("body").path("items");
            JsonNode list = items.isArray() ? items : json.createArrayNode();
            cache.put(k, Map.entry(Instant.now(), list));
            return list;
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            log.warn("DUR 조회 실패 ({}): {}", op, e.getClass().getSimpleName());
            throw new IllegalStateException("DUR 조회 실패");
        }
    }
}
