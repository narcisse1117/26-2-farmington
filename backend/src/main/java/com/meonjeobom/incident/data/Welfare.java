package com.meonjeobom.incident.data;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 한국사회보장정보원 중앙부처복지서비스 (static/data/welfare.json, data-tools/build_welfare.py 로 받음).
 * 지원 제도 규칙표의 각 제도를 복지로 서비스 ID와 이어서, 출처와 원문(지원 대상·선정 기준·신청 방법)을 붙인다.
 * 공개 서비스 안내라 개인 정보가 없다.
 */
@Component
public class Welfare {
    public record Service(String id, String name, String dept, String digest, String target, String criteria, String content,
                          List<String> apply, List<String> contacts, List<String> laws, String link, boolean detailed) {
        /** 근거로 보여 줄 원문 문단들 (상세를 아직 못 받았으면 요약 한 줄) */
        public List<String> passages() {
            List<String> p = new ArrayList<>();
            if (!digest.isBlank()) p.add(digest);
            for (String s : List.of(target, criteria, content)) for (String line : s.split("\n")) if (line.strip().length() > 8) p.add(line.strip());
            for (String a : apply) p.add("신청 방법 · " + a);
            return p;
        }
    }

    private final GeoData geo;
    private volatile Map<String, Service> byId;

    public Welfare(GeoData geo) { this.geo = geo; }

    public String source() { return geo.sourceOf("welfare"); }

    public Optional<Service> find(String id) { return id == null ? Optional.empty() : Optional.ofNullable(all().get(id)); }

    public Map<String, Service> all() {
        Map<String, Service> m = byId;
        if (m != null) return m;
        Map<String, Service> out = new LinkedHashMap<>();
        try {
            for (JsonNode n : geo.file("welfare").path("items")) {
                out.put(n.path("servId").asText(), new Service(n.path("servId").asText(), n.path("name").asText().strip(), n.path("dept").asText(),
                        n.path("digest").asText(), n.path("target").asText(), n.path("criteria").asText(), n.path("content").asText(),
                        strings(n.path("apply")), strings(n.path("contacts")), strings(n.path("laws")), n.path("link").asText(), n.path("detailed").asBoolean(false)));
            }
        } catch (RuntimeException e) { /* 파일이 없으면 규칙표 출처만 쓴다 */ }
        byId = Collections.unmodifiableMap(out);
        return byId;
    }

    private static List<String> strings(JsonNode a) {
        List<String> l = new ArrayList<>();
        a.forEach(x -> { if (!x.asText().isBlank()) l.add(x.asText()); });
        return l;
    }
}
