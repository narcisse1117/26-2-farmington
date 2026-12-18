package com.meonjeobom.incident;

import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.engine.Tool.Result;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 인지장애 예방 (계획서 표 8 ① "대화 패턴 분석을 통한 초조·환각 증세 조기 감지 및 알림").
 *
 * 한 번 한 말이 아니라 며칠에 걸친 패턴을 본다. 안부전화·봄이 대화에서 규칙(RedFlagRules)이 찾은
 * 인지 신호(환각·의심 / 초조·흥분 / 날짜·기억 혼동)를 날짜별로 모아, 코드가 세어 판단한다:
 *   - 최근 7일 중 신호가 들린 날 수, 그 전 7일과 비교 (늘고 있는지)
 *   - 초조·흥분은 한 번이면 '살펴봄'이지만, 7일 안에 2일 이상이면 인지장애 대응을 연다 (CallWatchAgent)
 *   - 7일 중 3일 이상이거나 지난주보다 늘면 '주의'
 * 말의 내용(인용)은 저장하지 않는다. 날짜·신호 종류·경로만. AI는 판단하지 않는다.
 */
@Service
public class CognitiveTrend {

    public static final Set<String> CODES = Set.of("HALLUC", "AGITATED", "CONFUSED");
    static final Map<String, String> LABEL = Map.of("HALLUC", "환각·의심", "AGITATED", "초조·흥분", "CONFUSED", "날짜·기억 혼동");
    static final String SOURCE = "안부전화·봄이 대화 기록 · 위험 신호 규칙으로 찾고 날짜별로 코드가 셈";
    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("M/d");

    public record Hit(LocalDate day, String code, String via) {}
    public record Summary(int days, int lastWeekDays, Map<String, Integer> byCode, List<String> dayList, boolean rising, boolean alert, String text) {}

    private final Map<Long, List<Hit>> hits = new ConcurrentHashMap<>();
    private final boolean demoMode;
    /** 지어낸 값만 있는 시연 가구 (demo.parent-id) */
    static final long DEMO_SENIOR = 1;

    public CognitiveTrend(@Value("${demo.mode:false}") boolean demoMode) {
        this.demoMode = demoMode;
        seedDemo();
    }

    public void record(long seniorId, String code, String via, LocalDateTime at) {
        if (!CODES.contains(code)) return;
        List<Hit> list = hits.computeIfAbsent(seniorId, k -> Collections.synchronizedList(new ArrayList<>()));
        list.add(new Hit(at.toLocalDate(), code, via));
        LocalDate cut = LocalDate.now().minusDays(30);
        list.removeIf(h -> h.day().isBefore(cut));
    }

    /** 규칙이 찾은 신호들 중 인지 신호만 기록 */
    public void record(long seniorId, Collection<String> codes, String via) {
        LocalDateTime now = LocalDateTime.now();
        for (String c : codes) record(seniorId, c, via, now);
    }

    /** 최근 7일 안에 이 신호(들)가 들린 날 수 */
    public int daysWith(long seniorId, Set<String> codes) {
        LocalDate from = LocalDate.now().minusDays(6);
        return (int) snapshot(seniorId).stream().filter(h -> codes.contains(h.code()) && !h.day().isBefore(from)).map(Hit::day).distinct().count();
    }

    public Summary summary(long seniorId) {
        LocalDate today = LocalDate.now(), from = today.minusDays(6), prevFrom = today.minusDays(13);
        List<Hit> all = snapshot(seniorId);
        List<Hit> week = all.stream().filter(h -> !h.day().isBefore(from) && !h.day().isAfter(today)).toList();
        int days = (int) week.stream().map(Hit::day).distinct().count();
        int last = (int) all.stream().filter(h -> !h.day().isBefore(prevFrom) && h.day().isBefore(from)).map(Hit::day).distinct().count();
        Map<String, Integer> byCode = new LinkedHashMap<>();
        for (String c : List.of("HALLUC", "AGITATED", "CONFUSED")) {
            int n = (int) week.stream().filter(h -> h.code().equals(c)).map(Hit::day).distinct().count();
            if (n > 0) byCode.put(c, n);
        }
        TreeMap<LocalDate, Set<String>> perDay = new TreeMap<>();
        week.forEach(h -> perDay.computeIfAbsent(h.day(), d -> new LinkedHashSet<>()).add(LABEL.get(h.code())));
        List<String> dayList = perDay.entrySet().stream().map(e -> e.getKey().format(MD) + " " + String.join("·", e.getValue())).toList();
        boolean rising = days > last && days >= 2;
        boolean alert = days >= 3 || rising;
        String kinds = byCode.entrySet().stream().map(e -> LABEL.get(e.getKey()) + " " + e.getValue() + "일").reduce((a, b) -> a + " · " + b).orElse("");
        String trendWord = days == 0 ? "최근 7일엔 들리지 않았어요"
                : rising ? "지난주 " + last + "일보다 늘고 있어요"
                : days < last ? "지난주 " + last + "일보다 줄었어요"
                : days == 1 ? "이번 주 처음 들렸어요 · 이어서 지켜봐요" : "지난주와 비슷해요";
        String text = days == 0 ? trendWord : "최근 7일 중 " + days + "일 · " + kinds + " · " + trendWord;
        return new Summary(days, last, byCode, dayList, rising, alert, text);
    }

    /** 예방 에이전트 도구: 인지장애 사고의 예방 줄 */
    public Result plan(Incident inc) {
        long sid = inc.senior.id();
        Summary s = summary(sid);
        List<Finding> f = new ArrayList<>();
        Source src = Source.now(SOURCE + (sid == DEMO_SENIOR ? " (시연 예시 기록 포함)" : ""));
        f.add(new Finding("대화 패턴 · " + s.text(), src));
        if (!s.dayList().isEmpty()) f.add(new Finding("들린 날 · " + String.join(" / ", s.dayList()), src));
        f.add(new Finding(s.alert()
                ? "주의 · 7일 중 3일 이상이거나 늘고 있어요 → 치매안심센터 선별검사를 앞당겨요 · 며칠 사이 갑자기 늘면 섬망부터 (오늘 진료)"
                : "기준 · 7일 중 3일 이상이거나 지난주보다 늘면 가족에게 먼저 알려요 · 초조는 2일째부터 대응을 열어요",
                Source.of("함께이음 대화 패턴 규칙 (코드) · 진단이 아니라 경고예요")));
        f.add(new Finding("저장하는 것 · 날짜와 신호 종류만 (부모님 말 원문은 남기지 않아요)", Source.of("함께이음 개인정보 원칙")));
        String head = s.days() == 0 ? "대화 패턴을 이어서 지켜봐요" : "대화 패턴 · 최근 7일 중 " + s.days() + "일" + (s.rising() ? " · 늘고 있어요" : "");
        return new Result(head, f);
    }

    public void reset() { hits.clear(); }

    public void forget(long seniorId) { hits.remove(seniorId); }

    /** 시연 가구: 지난 2주 대화 기록 예시 (날짜·종류만) */
    public void seedDemo() {   // 시연 모드와 상관없이 시연 가구에만 (실시간 병상·Gemini 는 그대로 쓰면서 예시 기록은 보이게)
        LocalDateTime now = LocalDateTime.now();
        record(DEMO_SENIOR, "CONFUSED", "AI 안부전화", now.minusDays(10));
        record(DEMO_SENIOR, "CONFUSED", "AI 안부전화", now.minusDays(4));
        record(DEMO_SENIOR, "AGITATED", "말벗 봄이 대화", now.minusDays(2));
    }

    private List<Hit> snapshot(long seniorId) {
        List<Hit> l = hits.get(seniorId);
        if (l == null) return List.of();
        synchronized (l) { return new ArrayList<>(l); }
    }
}
