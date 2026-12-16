package com.meonjeobom.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 지병·알레르기 찾기 (부모님·자녀 앱의 건강 정보 입력).
 * 목록은 resources/catalog/*.json (지병은 KCD-8 코드 포함). 외부 API 없이 서버 안에서 찾는다.
 * q가 비면 자주 쓰는 순서(파일 순서)로 앞에서부터 돌려준다.
 */
@RestController
@RequestMapping("/api/catalog")
public class CatalogController {

    public record Item(String name, String code, String group) {}

    private record Entry(Item item, List<String> keys) {}

    private final List<Entry> conditions;
    private final List<Entry> allergies;

    public CatalogController(ObjectMapper om) throws IOException {
        this.conditions = load(om, "catalog/conditions.json");
        this.allergies = load(om, "catalog/allergies.json");
    }

    @GetMapping("/conditions")
    public List<Item> conditions(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "12") int limit) {
        return search(conditions, q, limit);
    }

    @GetMapping("/allergies")
    public List<Item> allergies(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "12") int limit) {
        return search(allergies, q, limit);
    }

    /** 이름이 q로 시작 > 이름에 q 포함 > 다른 이름(별칭)·코드에 q 포함 순서 */
    static List<Item> search(List<Entry> list, String q, int limit) {
        String k = norm(q);
        int n = Math.max(1, Math.min(limit, 50));
        if (k.isEmpty()) return list.stream().limit(n).map(Entry::item).toList();
        List<int[]> hits = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            Entry e = list.get(i);
            String name = norm(e.item().name());
            int rank = name.startsWith(k) ? 0 : name.contains(k) ? 1 : e.keys().stream().anyMatch(a -> a.contains(k)) ? 2 : -1;
            if (rank >= 0) hits.add(new int[]{rank, i});
        }
        return hits.stream().sorted(Comparator.<int[]>comparingInt(h -> h[0]).thenComparingInt(h -> h[1]))
                .limit(n).map(h -> list.get(h[1]).item()).toList();
    }

    private static String norm(String s) { return s == null ? "" : s.replace(" ", "").toLowerCase(); }

    private static List<Entry> load(ObjectMapper om, String path) throws IOException {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            List<Entry> out = new ArrayList<>();
            for (JsonNode it : om.readTree(in).path("items")) {
                Item item = new Item(it.path("name").asText(), it.hasNonNull("code") ? it.path("code").asText() : null, it.path("group").asText());
                List<String> keys = new ArrayList<>();
                it.path("aliases").forEach(a -> keys.add(norm(a.asText())));
                if (item.code() != null) keys.add(norm(item.code()));
                out.add(new Entry(item, keys));
            }
            return out;
        }
    }
}
