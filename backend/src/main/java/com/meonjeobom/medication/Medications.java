package com.meonjeobom.medication;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 치료·회복 에이전트의 복약 관리.
 * - 복약표: 자녀가 넣은 약 이름에 붙은 '아침·점심·저녁·자기 전·하루 두/세 번'으로 때를 나눈다 (코드 규칙)
 * - DUR: 식약처 노인주의 성분 목록(내려받아 둔 파일)과 대조하고, 키가 있으면 식약처 DUR API로 병용금기 짝을 찾는다
 * 진단이 아니라 '의사·약사에게 여쭤볼 것'으로 보여 준다.
 */
@Component
public class Medications {
    public static final List<String> SLOTS = List.of("아침", "점심", "저녁", "자기 전", "시간 미정");

    public record Caution(String med, String ingredient, String why) {}

    public record PairWarn(String a, String b, String why) {}

    public record Check(List<Caution> elderly, List<PairWarn> pairs, boolean live, String source) {}

    record Elderly(String ingredient, String cls, String content) {}

    private static final Pattern DOSE = Pattern.compile("\\d");
    private static final String[] TIME_WORDS = {"하루 세 번", "하루 두 번", "1일 3회", "1일 2회", "자기 전", "취침 전", "아침", "점심", "저녁", "식후", "식전", "·", ","};
    private final List<Elderly> elderly;
    private final String dataSource;
    private final Optional<DurApi> api;

    @Autowired
    public Medications(ObjectMapper json, @Value("${public-data.key:}") String key, @Value("${dur.live:true}") boolean live) {
        this(json, live && key != null && !key.isBlank() ? Optional.of(new DurClient(json, key)) : Optional.empty());
    }

    public Medications(ObjectMapper json, Optional<DurApi> api) {
        this.api = api;
        try (InputStream in = Medications.class.getResourceAsStream("/catalog/dur_elderly.json")) {
            JsonNode root = json.readTree(in);
            List<Elderly> list = new ArrayList<>();
            for (JsonNode it : root.path("items"))
                list.add(new Elderly(it.path("ingredient").asText(), it.path("class").asText(""), it.path("content").isNull() ? null : it.path("content").asText(null)));
            // 긴 이름부터 (예: '덱시부프로펜'이 '이부프로펜'보다 먼저 맞게)
            list.sort(Comparator.comparingInt((Elderly e) -> e.ingredient().length()).reversed());
            this.elderly = List.copyOf(list);
            this.dataSource = root.path("source").asText() + " (" + root.path("fetched").asText() + " 내려받음)";
        } catch (Exception e) {
            throw new IllegalStateException("DUR 노인주의 목록(catalog/dur_elderly.json)을 읽지 못함", e);
        }
    }

    // ---------- 복약표 ----------

    /** 약 이름 → 때별 목록 (보여 줄 이름은 때 낱말을 뺀 것) */
    public static Map<String, List<String>> schedule(List<String> meds) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        SLOTS.forEach(s -> out.put(s, new ArrayList<>()));
        for (String m : meds == null ? List.<String>of() : meds) {
            String name = display(m);
            Set<String> slots = new LinkedHashSet<>();
            if (m.contains("하루 세 번") || m.contains("1일 3회")) slots.addAll(List.of("아침", "점심", "저녁"));
            if (m.contains("하루 두 번") || m.contains("1일 2회")) slots.addAll(List.of("아침", "저녁"));
            if (m.contains("아침")) slots.add("아침");
            if (m.contains("점심")) slots.add("점심");
            if (m.contains("저녁")) slots.add("저녁");
            if (m.contains("자기 전") || m.contains("취침")) slots.add("자기 전");
            if (slots.isEmpty()) slots.add("시간 미정");
            for (String s : SLOTS) if (slots.contains(s)) out.get(s).add(name);
        }
        return out;
    }

    /** "메트포르민 500mg 아침·저녁" → "메트포르민 500mg" */
    public static String display(String med) {
        String s = med;
        for (String w : TIME_WORDS) s = s.replace(w, " ");
        return s.replaceAll("\\s+", " ").strip();
    }

    /** 품목 검색에 쓸 이름: 앞 낱말에서 숫자·제형을 뺀 것 ("아모디핀정5mg" → "아모디핀") */
    static String token(String med) {
        String first = display(med).split(" ")[0];
        Matcher m = DOSE.matcher(first);
        if (m.find()) first = first.substring(0, m.start());
        return first.replaceAll("(서방정|연질캡슐|캡슐|정|시럽|과립|액)$", "");
    }

    // ---------- DUR ----------

    public Check check(List<String> meds) {
        List<String> list = meds == null ? List.of() : meds;
        Map<String, Caution> cautions = new LinkedHashMap<>();
        for (String m : list) {
            for (Elderly e : elderly) {
                if (m.contains(e.ingredient())) {
                    cautions.putIfAbsent(display(m) + "|" + e.ingredient(), new Caution(display(m), e.ingredient(), why(e)));
                    break;
                }
            }
        }
        List<PairWarn> pairs = new ArrayList<>();
        boolean live = false;
        if (api.isPresent()) {
            try {
                for (String m : list) {
                    String t = token(m);
                    if (t.length() < 2) continue;
                    for (String ing : api.get().elderly(t)) {
                        Elderly e = elderly.stream().filter(x -> x.ingredient().equals(ing)).findFirst().orElse(new Elderly(ing, "", null));
                        cautions.putIfAbsent(display(m) + "|" + ing, new Caution(display(m), ing, why(e)));
                    }
                    for (DurApi.Pair p : api.get().taboo(t)) {
                        for (String other : list) {
                            if (other.equals(m) || !other.contains(p.b())) continue;
                            boolean dup = pairs.stream().anyMatch(x -> x.a().equals(display(other)) && x.b().equals(display(m)));
                            if (!dup) pairs.add(new PairWarn(display(m), display(other), p.why().isBlank() ? "함께 드시면 안 되는 조합이에요" : p.why()));
                        }
                    }
                }
                live = true;
            } catch (RuntimeException e) {
                live = false; // 내려받아 둔 노인주의 목록만으로
            }
        }
        // 같은 약에 성분이 여럿 걸려도 하나만
        Map<String, Caution> byMed = new LinkedHashMap<>();
        for (Caution c : cautions.values()) byMed.putIfAbsent(c.med(), c);
        return new Check(List.copyOf(byMed.values()), pairs, live,
                dataSource + (live ? " · 병용금기는 식약처 DUR API로 확인" : ""));
    }

    static String why(Elderly e) {
        if (e.content() != null && !e.content().isBlank()) return e.content();
        String c = e.cls();
        if (c.contains("해열") || c.contains("소염")) return "노인은 위장 출혈·신장 부작용이 생기기 쉬운 성분이에요. 오래 드시면 의사와 상의하세요";
        if (c.contains("정신신경") || c.contains("최면진정") || c.contains("중추신경") || c.contains("항전간")) return "어지럽거나 졸려서 넘어질 위험이 커질 수 있어요";
        if (c.contains("항히스타민") || c.contains("진토") || c.contains("진경") || c.contains("자율신경") || c.contains("비뇨")) return "졸림·혼동·변비·소변 보기 어려움이 생기기 쉬워요";
        if (c.contains("마약") || c.contains("아편")) return "졸림·변비가 생기고 숨이 약해질 수 있어요";
        return "노인에게 부작용이 생기기 쉬워 주의가 필요한 성분이에요";
    }
}
