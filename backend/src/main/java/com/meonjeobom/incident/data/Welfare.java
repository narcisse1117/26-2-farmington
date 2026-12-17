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

    public Welfare(GeoData geo) {
        this.geo = geo;
        com.meonjeobom.incident.AdminForms.welfare(this); // 신청서 초안이 근거 원문을 찾을 수 있게
    }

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

    /** 근거 원문 한 문단 (어느 서비스의 어느 칸에서 왔는지) */
    public record Passage(String text, String serviceId, String serviceName, String link, double score) {}

    /**
     * 검색 (RAG의 R): 질문과 원문 문단을 글자 두 개 단위(바이그램)로 겹치는 정도로 점수 매겨 상위 k개.
     * serviceId 가 있으면 그 서비스 원문 안에서만 찾는다. 외부 LLM 없이 코드로 찾고, 찾은 원문은 그대로 인용한다.
     */
    public List<Passage> search(String query, String serviceId, int k) {
        Set<String> q = grams(query);
        if (q.isEmpty()) return List.of();
        List<Passage> all = new ArrayList<>();
        for (Service s : serviceId == null ? all().values() : find(serviceId).map(List::of).orElse(List.of())) {
            for (String p : s.passages()) {
                Set<String> g = grams(p);
                if (g.isEmpty()) continue;
                long hit = q.stream().filter(g::contains).count();
                if (hit == 0) continue;
                double score = hit / Math.sqrt((double) q.size() * g.size());
                all.add(new Passage(p.length() > 220 ? p.substring(0, 220) + "…" : p, s.id(), s.name(), s.link(), score));
            }
        }
        return all.stream().sorted(Comparator.comparingDouble(Passage::score).reversed()).limit(k).toList();
    }

    static Set<String> grams(String s) {
        Set<String> out = new HashSet<>();
        if (s == null) return out;
        String t = s.replaceAll("[^가-힣A-Za-z0-9]", "");
        for (int i = 0; i + 1 < t.length(); i++) out.add(t.substring(i, i + 2));
        return out;
    }

    private static List<String> strings(JsonNode a) {
        List<String> l = new ArrayList<>();
        a.forEach(x -> { if (!x.asText().isBlank()) l.add(x.asText()); });
        return l;
    }
}
