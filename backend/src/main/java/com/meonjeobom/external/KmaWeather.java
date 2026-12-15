package com.meonjeobom.external;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.care.Weather;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 기상청 API (공공데이터포털, .env 의 DATA_GO_KR_KEY).
 * - 특보 현황 getPwnStatus: 지금 발효 중인 특보를 "o 한파주의보 : 서울(동북권, …), …" 같은 글로 준다 → 서울이 든 한파·폭염만 고른다
 * - 초단기 실황 getUltraSrtNcst: 중구(격자 60,127) 현재 기온
 */
@Component
public class KmaWeather {

    private static final String BASE = "https://apis.data.go.kr/1360000/";
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    /** "o 한파경보 : 서울(…), 경기도(…)" 한 줄 */
    private static final Pattern LINE = Pattern.compile("(한파|폭염)(주의보|경보)\\s*:\\s*([^\\n]*)");

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper json;
    private final String key;

    public KmaWeather(ObjectMapper json, @Value("${public-data.key:}") String key) {
        this.json = json;
        this.key = key;
    }

    public boolean ready() { return !key.isBlank(); }

    /** 지금 서울의 한파·폭염 특보 + 중구 기온. 실패하면 예외 */
    public Weather now() {
        JsonNode status = get("WthrWrnInfoService/getPwnStatus", Map.of());
        StringBuilder text = new StringBuilder();
        for (JsonNode item : status) item.elements().forEachRemaining(v -> text.append(v.asText("")).append('\n'));
        Alert alert = parse(text.toString());
        Double temp = null;
        try { temp = tempJunggu(); } catch (RuntimeException ignored) { /* 기온은 없어도 된다 */ }
        return new Weather(alert.kind(), alert.level(), temp, "기상청", LocalDateTime.now());
    }

    public record Alert(Weather.Kind kind, String level) {}

    /** 특보 현황 글에서 서울이 든 한파·폭염 특보를 고른다. 경보가 주의보보다 우선 */
    public static Alert parse(String text) {
        Weather.Kind kind = Weather.Kind.NONE;
        String level = null;
        Matcher m = LINE.matcher(text == null ? "" : text);
        while (m.find()) {
            if (!m.group(3).contains("서울")) continue;
            if (kind == Weather.Kind.NONE || "경보".equals(m.group(2))) {
                kind = "한파".equals(m.group(1)) ? Weather.Kind.COLD : Weather.Kind.HEAT;
                level = m.group(2);
            }
        }
        return new Alert(kind, level);
    }

    private Double tempJunggu() {
        // 실황은 매시 정각 자료가 40분쯤 뒤에 나온다
        LocalDateTime base = LocalDateTime.now(SEOUL).minusMinutes(45);
        JsonNode items = get("VilageFcstInfoService_2.0/getUltraSrtNcst", Map.of(
                "base_date", base.format(DateTimeFormatter.BASIC_ISO_DATE),
                "base_time", base.format(DateTimeFormatter.ofPattern("HH")) + "00",
                "nx", "60", "ny", "127"));
        for (JsonNode i : items) {
            if ("T1H".equals(i.path("category").asText())) return i.path("obsrValue").asDouble();
        }
        return null;
    }

    private JsonNode get(String path, Map<String, String> params) {
        StringBuilder q = new StringBuilder("serviceKey=").append(enc(key)).append("&pageNo=1&numOfRows=100&dataType=JSON");
        params.forEach((k, v) -> q.append('&').append(k).append('=').append(enc(v)));
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(BASE + path + "?" + q)).timeout(Duration.ofSeconds(15)).GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            JsonNode root = json.readTree(res.body()).path("response");
            String code = root.path("header").path("resultCode").asText();
            if ("03".equals(code)) return json.createArrayNode(); // NO_DATA
            if (!"00".equals(code)) throw new IllegalStateException("기상청 " + path + " 실패: " + root.path("header").path("resultMsg").asText());
            return root.path("body").path("items").path("item");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("기상청 요청 중단", e);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("기상청 요청 실패: " + e.getMessage(), e);
        }
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }
}
