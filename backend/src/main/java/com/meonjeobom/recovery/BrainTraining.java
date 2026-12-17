package com.meonjeobom.recovery;

import com.fasterxml.jackson.core.type.TypeReference;
import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.data.Profiles;
import com.meonjeobom.state.StateStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 두뇌 체조 (계획서 표 8 ① 치료·회복 "인지 저하 속도 지연을 위한 비대면 인지 재활 훈련").
 * 하루 3문제 (날짜 감각 · 셈 · 낱말 분류), 세 가지 중 고르기. 문제와 정답은 코드가 만들고 채점도 코드가 한다 (AI 채점 없음).
 * 점수 추세는 가족 화면에 보이지만 진단이 아니다: 떨어지면 치매안심센터 검진을 권할 뿐이다.
 */
@Service
public class BrainTraining {
    public record Question(String id, String kind, String text, List<String> options) {}

    /** answered: 문제 id → 고른 답 · correct: 맞힌 문제 id */
    public record Day(Map<String, String> answered, Set<String> correct) {}

    public record Today(LocalDate date, List<Question> questions, Map<String, String> answered, Set<String> correct, boolean done, String note) {}

    public record Answer(boolean correct, String right, String say, Today today) {}

    public record DayScore(LocalDate date, int score, boolean example) {}

    /** trend: 앞 절반 평균 → 뒤 절반 평균 (코드 계산). flag: 떨어지면 검진 권유 */
    public record Report(List<DayScore> days, double average, String trend, String flag, String note) {}

    static final String NOTE = "두뇌 체조는 매일 하는 습관 훈련이에요 · 점수는 진단이 아니에요";

    private final Profiles profiles;
    private final Map<Long, Map<LocalDate, Day>> log = new ConcurrentHashMap<>();
    private final Set<Long> example = ConcurrentHashMap.newKeySet();
    @Autowired(required = false) private StateStore store;

    public BrainTraining(Profiles profiles) {
        this.profiles = profiles;
        seedDemo();
    }

    // ---------- 문제 (날마다 같은 문제, 코드가 만든다) ----------

    private static final String[][] SORT = {
            {"다음 중 탈것은 무엇일까요", "기차", "사과", "연필"},
            {"다음 중 과일은 무엇일까요", "배", "의자", "양말"},
            {"다음 중 바다에 사는 것은 무엇일까요", "고등어", "참새", "토끼"},
            {"다음 중 겨울에 쓰는 것은 무엇일까요", "목도리", "부채", "수영복"},
            {"다음 중 부엌에서 쓰는 것은 무엇일까요", "냄비", "빗자루", "우산"},
            {"다음 중 꽃은 무엇일까요", "진달래", "호박", "참외"},
            {"다음 중 악기는 무엇일까요", "장구", "주전자", "베개"}};

    public static List<Question> questions(LocalDate d) {
        int n = d.getDayOfYear();
        Random r = new Random(d.toEpochDay());
        String today = korean(d.getDayOfWeek());
        List<Question> q = new ArrayList<>();
        q.add(new Question("day", "날짜 감각", "오늘은 무슨 요일이에요?",
                shuffle(List.of(today, korean(d.plusDays(2).getDayOfWeek()), korean(d.minusDays(3).getDayOfWeek())), r)));
        int a = 100 - 7 * (n % 6), b = 7;
        q.add(new Question("calc", "셈", a + "에서 " + b + "을 빼면 얼마예요?", shuffle(List.of(String.valueOf(a - b), String.valueOf(a - b + 10), String.valueOf(a - b - 3)), r)));
        String[] s = SORT[n % SORT.length];
        q.add(new Question("sort", "낱말 분류", s[0] + "?", shuffle(List.of(s[1], s[2], s[3]), r)));
        return q;
    }

    /** 정답 (코드가 안다) */
    static String right(LocalDate d, String id) {
        return switch (id) {
            case "day" -> korean(d.getDayOfWeek());
            case "calc" -> String.valueOf(100 - 7 * (d.getDayOfYear() % 6) - 7);
            case "sort" -> SORT[d.getDayOfYear() % SORT.length][1];
            default -> throw new CareException("없는 문제예요: " + id);
        };
    }

    private static String korean(DayOfWeek w) { return w.getDisplayName(TextStyle.FULL, Locale.KOREAN); }

    private static List<String> shuffle(List<String> l, Random r) { List<String> c = new ArrayList<>(l); Collections.shuffle(c, r); return c; }

    // ---------- 부모님 ----------

    public Today today(long seniorId) {
        profiles.senior(seniorId);
        LocalDate d = LocalDate.now();
        Day day = log.getOrDefault(seniorId, Map.of()).getOrDefault(d, new Day(Map.of(), Set.of()));
        return new Today(d, questions(d), day.answered(), day.correct(), day.answered().size() >= 3, NOTE);
    }

    public synchronized Answer answer(long seniorId, String questionId, String choice) {
        profiles.senior(seniorId);
        LocalDate d = LocalDate.now();
        String right = right(d, questionId);
        Day day = log.computeIfAbsent(seniorId, k -> new ConcurrentHashMap<>()).getOrDefault(d, new Day(Map.of(), Set.of()));
        if (day.answered().containsKey(questionId)) throw new CareException("오늘은 이미 푸신 문제예요");
        boolean ok = right.equals(choice == null ? "" : choice.strip());
        Map<String, String> ans = new LinkedHashMap<>(day.answered());
        ans.put(questionId, choice);
        Set<String> correct = new LinkedHashSet<>(day.correct());
        if (ok) correct.add(questionId);
        log.get(seniorId).put(d, new Day(Map.copyOf(ans), Set.copyOf(correct)));
        changed();
        String say = ok ? "맞았어요! 잘하셨어요" : "괜찮아요, 정답은 '" + right + "'이에요";
        return new Answer(ok, right, say, today(seniorId));
    }

    // ---------- 자녀 ----------

    /** 최근 days일 점수. 앞 절반과 뒤 절반 평균을 견줘 추세를 말한다 (0.5점 넘게 떨어지면 검진 권유) */
    public Report report(long seniorId, int days) {
        profiles.senior(seniorId);
        LocalDate to = LocalDate.now();
        List<DayScore> rows = new ArrayList<>();
        Map<LocalDate, Day> m = log.getOrDefault(seniorId, Map.of());
        for (LocalDate d = to.minusDays(days - 1L); !d.isAfter(to); d = d.plusDays(1)) {
            Day day = m.get(d);
            if (day != null && day.answered().size() >= 3) rows.add(new DayScore(d, day.correct().size(), example.contains(seniorId) && d.isBefore(to)));
        }
        if (rows.isEmpty()) return new Report(List.of(), 0, "아직 기록이 없어요", null, NOTE);
        double avg = Math.round(rows.stream().mapToInt(DayScore::score).average().orElse(0) * 10) / 10.0;
        String trend = "기록이 더 쌓이면 추세를 볼게요";
        String flag = null;
        if (rows.size() >= 4) {
            int h = rows.size() / 2;
            double first = rows.subList(0, h).stream().mapToInt(DayScore::score).average().orElse(0);
            double last = rows.subList(h, rows.size()).stream().mapToInt(DayScore::score).average().orElse(0);
            double diff = Math.round((last - first) * 10) / 10.0;
            trend = diff >= 0.5 ? "좋아지고 있어요 (+" + diff + "점)" : diff <= -0.5 ? "조금 떨어졌어요 (" + diff + "점)" : "비슷하게 유지돼요";
            if (diff <= -0.5) flag = "점수가 떨어지고 있어요 · 치매안심센터 선별검사(무료)를 권해요";
        }
        return new Report(List.copyOf(rows), avg, trend, flag, NOTE + (example.contains(seniorId) ? " · 지난 기록은 시연 예시" : ""));
    }

    /** 시연 가구: 지난 6일 예시 점수 (3·3·2·3·2·2) */
    public void seedDemo() {
        long id = profiles.demoSeniorId();
        Map<LocalDate, Day> m = new ConcurrentHashMap<>();
        int[] scores = {3, 3, 2, 3, 2, 2};
        for (int i = 0; i < scores.length; i++) {
            LocalDate d = LocalDate.now().minusDays(scores.length - i);
            Map<String, String> ans = new LinkedHashMap<>();
            Set<String> ok = new LinkedHashSet<>();
            List<String> ids = List.of("day", "calc", "sort");
            for (int k = 0; k < 3; k++) {
                ans.put(ids.get(k), k < scores[i] ? right(d, ids.get(k)) : "(예시 오답)");
                if (k < scores[i]) ok.add(ids.get(k));
            }
            m.put(d, new Day(Map.copyOf(ans), Set.copyOf(ok)));
        }
        log.put(id, m);
        example.add(id);
    }

    public void reset() { log.clear(); example.clear(); seedDemo(); changed(); }

    public void forget(long seniorId) { log.remove(seniorId); example.remove(seniorId); changed(); }

    private void changed() {
        if (store != null) store.mark("brain", () -> {
            Map<Long, Map<LocalDate, Day>> c = new HashMap<>();
            log.forEach((k, v) -> c.put(k, Map.copyOf(v)));
            return c;
        });
    }

    @EventListener(ApplicationReadyEvent.class)
    public void restore() {
        if (store == null) return;
        store.load("brain").ifPresent(n -> {
            try {
                Map<Long, Map<LocalDate, Day>> m = store.json().convertValue(n, new TypeReference<Map<Long, Map<LocalDate, Day>>>() {});
                m.forEach((k, v) -> { log.put(k, new ConcurrentHashMap<>(v)); if (k != profiles.demoSeniorId()) example.remove(k); });
            } catch (RuntimeException e) { /* 되살리지 못하면 새로 */ }
        });
    }
}
