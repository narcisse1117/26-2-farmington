package com.meonjeobom.external;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;

/**
 * 주소 → 좌표·행정동 (카카오 로컬 API, .env 의 KAKAO_REST_KEY).
 * 자녀가 부모님 집 주소를 넣으면 관제 지도에 집을 찍고 가까운 응급실을 고르는 데 쓴다.
 * 키가 없거나 못 찾으면 빈 값 (가입은 그대로 된다).
 */
@Component
public class KakaoGeo {

    public record Place(double lat, double lng, String gu, String dong) {}

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper json;
    private final String key;

    public KakaoGeo(ObjectMapper json, @Value("${kakao.rest-key:}") String key) {
        this.json = json;
        this.key = key;
    }

    public Optional<Place> find(String address) {
        if (key.isBlank() || address == null || address.isBlank()) return Optional.empty();
        try {
            JsonNode docs = get("https://dapi.kakao.com/v2/local/search/address.json?query=" + enc(address.strip())).path("documents");
            if (docs.isEmpty()) return Optional.empty();
            JsonNode d = docs.get(0);
            JsonNode a = d.path("address"); // 지번 주소 쪽에 행정동(region_3depth_h_name)이 있다
            if (a.isMissingNode() || a.isNull()) a = d.path("road_address");
            String gu = a.path("region_2depth_name").asText("");
            String dong = a.path("region_3depth_h_name").asText("");
            if (dong.isBlank()) dong = a.path("region_3depth_name").asText("");
            return Optional.of(new Place(d.path("y").asDouble(), d.path("x").asDouble(), gu, dong.isBlank() ? null : dong));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private JsonNode get(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8))
                    .header("Authorization", "KakaoAK " + key).GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) throw new IllegalStateException("카카오 " + res.statusCode());
            return json.readTree(res.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("중단");
        } catch (java.io.IOException e) {
            throw new IllegalStateException("카카오 연결 실패");
        }
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }
}
