package com.meonjeobom.incident.data;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/** static/data/*.json (data-tools 가 만든 공공데이터) 에서 가까운 곳을 찾는다 */
@Component
public class GeoData {
    public record Place(String id, String name, String gu, String addr, String tel, Double lat, Double lng, double km, JsonNode raw) {}

    private final ObjectMapper json;
    private final Map<String, JsonNode> files = new ConcurrentHashMap<>();

    public GeoData(ObjectMapper json) { this.json = json; }

    public JsonNode file(String name) {
        return files.computeIfAbsent(name, n -> {
            try (InputStream in = GeoData.class.getResourceAsStream("/static/data/" + n + ".json")) {
                if (in == null) throw new IllegalStateException("데이터 없음: " + n);
                return json.readTree(in);
            } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        });
    }

    public String sourceOf(String name) { return file(name).path("source").asText(name); }

    /** 주민센터·행정복지센터 이름: "개포1동주민센터(1층민원실)"처럼 괄호가 붙은 것도 받는다 */
    static final java.util.regex.Pattern OFFICE = java.util.regex.Pattern.compile(".*(주민센터|행정복지센터)\\s*(\\(.*\\))?$");

    /** 가장 가까운 주민센터·행정복지센터 (한파쉼터 목록에서). 이름 뒤 괄호(민원실 위치·임시청사)는 뗀다 */
    public Place nearestOffice(Double lat, Double lng) {
        if (lat == null || lng == null) return null;
        return nearest("shelter", lat, lng, 1, n -> OFFICE.matcher(n.path("name").asText()).matches()).stream().findFirst()
                .map(p -> new Place(p.id(), p.name().replaceAll("\\s*\\(.*\\)$", ""), p.gu(), p.addr(), p.tel(), p.lat(), p.lng(), p.km(), p.raw()))
                .orElse(null);
    }

    public List<Place> nearest(String name, Double lat, Double lng, int n) { return nearest(name, lat, lng, n, p -> true); }

    public List<Place> nearest(String name, Double lat, Double lng, int n, Predicate<JsonNode> filter) {
        double la = lat == null ? 37.5636 : lat, lo = lng == null ? 126.9976 : lng;
        List<Place> all = new ArrayList<>();
        for (JsonNode it : file(name).path("items")) {
            if (!it.hasNonNull("lat") || !it.hasNonNull("lng") || !filter.test(it)) continue;
            double km = km(la, lo, it.get("lat").asDouble(), it.get("lng").asDouble());
            all.add(new Place(it.path("id").asText(null), it.path("name").asText(), it.path("gu").asText(null), it.path("addr").asText(null),
                    it.path("tel").asText(null), it.get("lat").asDouble(), it.get("lng").asDouble(), Math.round(km * 10) / 10.0, it));
        }
        all.sort(Comparator.comparingDouble(Place::km));
        return all.subList(0, Math.min(n, all.size()));
    }

    /** 좌표가 속한 구 (가장 가까운 지구대의 구) */
    public String guOf(Double lat, Double lng) {
        List<Place> p = nearest("police", lat, lng, 1);
        return p.isEmpty() ? null : p.get(0).gu();
    }

    public static double km(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1), dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 6371 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
