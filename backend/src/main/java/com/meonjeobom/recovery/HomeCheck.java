package com.meonjeobom.recovery;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.data.GeoData;
import com.meonjeobom.incident.data.Profiles;
import com.meonjeobom.state.StateStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 집 낙상 위험 점검 (계획서 표 8 ③ 예방 "주거 환경 개선 솔루션 제안").
 * 가족이 방마다 '그래요/아니에요'로 답하면 코드가 위험 점수를 매기고, 고칠 방법과 도와주는 곳(장기요양 복지용구 · 같은 구 낙상예방·주거개선 기관)을 잇는다.
 * 사진 분석은 하지 않는다 (가족이 보고 답한다).
 */
@Service
public class HomeCheck {
    /** risky: 이 문장이 '그렇다'면 위험 · aid: 장기요양 복지용구로 살 수 있는 것 */
    public record Item(String id, String room, String question, int weight, String fix, boolean aid) {}

    public record Saved(Map<String, Boolean> answers, LocalDateTime at, boolean example) {}

    public record Result(List<Item> items, Map<String, Boolean> answers, int score, String level, List<String> fixes, List<String> helpers,
                         String summary, boolean example, String note) {}

    public static final List<Item> ITEMS = List.of(
            new Item("bath_bar", "욕실", "변기·욕조 옆에 붙잡을 손잡이가 없어요", 3, "변기·욕조 옆에 안전손잡이 달기", true),
            new Item("bath_mat", "욕실", "바닥에 미끄럼 방지 매트가 없어요", 3, "욕실 바닥에 미끄럼 방지 매트 깔기", true),
            new Item("door_sill", "현관·방", "문턱이 높아 발이 걸려요", 2, "문턱 없애기 또는 경사판 놓기", false),
            new Item("night_light", "침실→화장실", "밤에 켜지는 등이 없어요", 2, "침실에서 화장실까지 동작 감지 야간등", false),
            new Item("floor_wire", "거실", "바닥에 전선·작은 깔개가 있어요", 2, "전선은 벽으로 붙이고 작은 깔개는 치우기", false),
            new Item("stair_rail", "계단", "난간이 없거나 한쪽에만 있어요", 2, "계단 양쪽에 난간", false),
            new Item("bed_high", "침실", "침대에서 일어나기 힘들어하세요", 1, "침대 높이를 무릎 높이로 맞추고 옆에 손잡이", true),
            new Item("shoes", "집 안", "슬리퍼나 헐렁한 실내화를 신으세요", 1, "뒤꿈치가 있는 실내화나 미끄럼 방지 양말", true));

    static final String NOTE = "가족이 보고 답한 점검표로 코드가 점수를 매겨요 · 사진 분석은 하지 않아요";

    private final Profiles profiles;
    private final GeoData geo;
    private final Map<Long, Saved> saved = new ConcurrentHashMap<>();
    @Autowired(required = false) private StateStore store;

    public HomeCheck(Profiles profiles, GeoData geo) {
        this.profiles = profiles;
        this.geo = geo;
        seedDemo();
    }

    public Result get(long seniorId) {
        profiles.senior(seniorId);
        Saved s = saved.get(seniorId);
        return result(seniorId, s == null ? Map.of() : s.answers(), s != null && s.example());
    }

    /** answers: 문항 id → 그렇다(true)/아니다(false). 모르는 id 는 거절 */
    public Result save(long seniorId, Map<String, Boolean> answers) {
        profiles.senior(seniorId);
        Set<String> ids = new HashSet<>();
        ITEMS.forEach(i -> ids.add(i.id()));
        Map<String, Boolean> merged = new LinkedHashMap<>(saved.containsKey(seniorId) ? saved.get(seniorId).answers() : Map.of());
        for (var e : answers.entrySet()) {
            if (!ids.contains(e.getKey())) throw new CareException("없는 점검 문항이에요: " + e.getKey());
            if (e.getValue() != null) merged.put(e.getKey(), e.getValue());
        }
        saved.put(seniorId, new Saved(Map.copyOf(merged), LocalDateTime.now(), false));
        changed();
        return get(seniorId);
    }

    Result result(long seniorId, Map<String, Boolean> answers, boolean example) {
        List<Item> risky = ITEMS.stream().filter(i -> Boolean.TRUE.equals(answers.get(i.id()))).toList();
        int score = risky.stream().mapToInt(Item::weight).sum();
        String level = answers.isEmpty() ? "아직 안 함" : score == 0 ? "낮음" : score <= 4 ? "주의" : "위험";
        List<String> fixes = risky.stream().map(i -> i.room() + " · " + i.fix()).toList();
        List<String> helpers = new ArrayList<>();
        if (risky.stream().anyMatch(Item::aid)) {
            var health = profiles.healthOrEmpty(seniorId);
            String grade = health.careGrade();
            boolean graded = com.meonjeobom.incident.AdminForms.graded(health);
            helpers.add(graded ? "장기요양 " + grade + " · 복지용구로 안전손잡이·미끄럼 방지 매트·양말을 살 수 있어요 (일반 본인부담 15%)"
                    : "장기요양 등급이 있으면 복지용구로 안전손잡이·미끄럼 방지 매트를 살 수 있어요 · 등급 신청은 공단 1577-1000");
        }
        String gu = profiles.senior(seniorId).gu();
        int n = 0;
        if (!risky.isEmpty()) for (JsonNode it : geo.file("care").path("items")) {
            if (!it.path("gu").asText().equals(gu)) continue;
            for (JsonNode s : it.path("services")) {
                String p = s.path("program").asText(), sub = s.path("sub").asText();
                if (p.contains("낙상") || sub.equals("주거공간개선")) {
                    helpers.add(p.strip() + " · " + it.path("name").asText() + (it.path("tel").asText().isBlank() ? "" : " ☎ " + it.path("tel").asText()));
                    n++;
                    break;
                }
            }
            if (n >= 2) break;
        }
        String summary = answers.isEmpty() ? "집 점검표를 채우면 넘어지기 쉬운 곳과 고칠 방법을 알려 드려요"
                : risky.isEmpty() ? "점검한 곳에서 넘어질 위험이 크지 않아요"
                : "넘어지기 쉬운 곳 " + risky.size() + "곳 · 위험 점수 " + score + "/" + ITEMS.stream().mapToInt(Item::weight).sum() + " (" + level + ") · 먼저 " + fixes.get(0);
        return new Result(ITEMS, answers, score, level, fixes, helpers, summary, example, NOTE + (example ? " · 지금 답은 시연 예시예요" : ""));
    }

    /** 시연 가구: 욕실 손잡이·매트 없음, 문턱 높음 (예시) */
    public void seedDemo() {
        saved.put(profiles.demoSeniorId(), new Saved(Map.of("bath_bar", true, "bath_mat", true, "door_sill", true, "night_light", false,
                "floor_wire", false, "stair_rail", true, "bed_high", false, "shoes", false), LocalDateTime.now(), true));
    }

    public void reset() { saved.clear(); seedDemo(); changed(); }

    public void forget(long seniorId) { saved.remove(seniorId); changed(); }

    private void changed() { if (store != null) store.mark("homecheck", () -> Map.copyOf(saved)); }

    @EventListener(ApplicationReadyEvent.class)
    public void restore() {
        if (store == null) return;
        store.load("homecheck").ifPresent(n -> {
            try { saved.putAll(store.json().convertValue(n, new TypeReference<Map<Long, Saved>>() {})); } catch (RuntimeException e) { /* 새로 */ }
        });
    }
}
