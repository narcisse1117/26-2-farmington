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
import java.util.List;
import java.util.Optional;

/**
 * 주소 → 좌표·행정동 (카카오 로컬 API, .env 의 KAKAO_REST_KEY).
 * 자녀가 부모님 집 주소를 넣으면 관제 지도에 집을 찍고 가까운 응급실을 고르는 데 쓴다.
 * 키가 없거나 못 찾으면 빈 값 (가입은 그대로 된다).
 */
@Component
public class KakaoGeo {

    public record Place(double lat, double lng, String gu, String dong) {}

    /** 주소 검색 결과 하나. label: 보여 줄 주소(도로명 우선) · region: "서울 중구" · dong: 행정동 */
    public record Address(String label, String jibun, String region, String dong, double lat, double lng) {}

    public boolean enabled() { return !key.isBlank(); }

    /** 주소로 먼저 찾고, 없으면 장소 이름(아파트·건물)으로 찾는다 */
    public List<Address> search(String q) {
        if (!enabled() || q == null || q.isBlank()) return List.of();
        List<Address> out = parseAddresses(get("https://dapi.kakao.com/v2/local/search/address.json?size=10&query=" + enc(q.strip())));
        if (!out.isEmpty()) return out;
        return parseKeywords(get("https://dapi.kakao.com/v2/local/search/keyword.json?size=10&query=" + enc(q.strip())));
    }

    public static List<Address> parseAddresses(JsonNode body) {
        List<Address> out = new java.util.ArrayList<>();
        for (JsonNode d : body.path("documents")) {
            JsonNode a = d.path("address"), r = d.path("road_address");
            JsonNode parts = a.isMissingNode() || a.isNull() ? r : a;
            String region = (parts.path("region_1depth_name").asText("") + " " + parts.path("region_2depth_name").asText("")).strip();
            String dong = parts.path("region_3depth_h_name").asText("");
            if (dong.isBlank()) dong = parts.path("region_3depth_name").asText("");
            String road = r.isMissingNode() || r.isNull() ? "" : r.path("address_name").asText("");
            String building = r.isMissingNode() || r.isNull() ? "" : r.path("building_name").asText("");
            String label = road.isBlank() ? d.path("address_name").asText("") : road + (building.isBlank() ? "" : " (" + building + ")");
            out.add(new Address(label, d.path("address_name").asText(""), region, dong.isBlank() ? null : dong, d.path("y").asDouble(), d.path("x").asDouble()));
        }
        return out;
    }

    static List<Address> parseKeywords(JsonNode body) {
        List<Address> out = new java.util.ArrayList<>();
        for (JsonNode d : body.path("documents")) {
            String jibun = d.path("address_name").asText("");
            String road = d.path("road_address_name").asText("");
            String[] t = jibun.split(" ");
            String region = t.length >= 2 ? t[0] + " " + t[1] : jibun;
            out.add(new Address((road.isBlank() ? jibun : road) + " (" + d.path("place_name").asText("") + ")", jibun, region, null,
                    d.path("y").asDouble(), d.path("x").asDouble()));
        }
        return out;
    }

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
