package com.meonjeobom.incident;

import com.meonjeobom.care.CareService;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.data.Profiles;
import com.meonjeobom.incident.engine.Tool.Result;
import com.meonjeobom.push.Notifier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 급성통증 예방 (계획서 표 8 ② "활동 데이터 기반 통증 전조 증상(수면 장애 등) 추적 모니터링").
 *
 * 응급까지는 아닌 몸 신호를 날짜별로 모은다: 안부전화·봄이 대화에서 규칙이 찾은 수면 문제·두통·어지러움·메스꺼움,
 * 부모님 앱 '오늘 몸 상태'의 '아파요'. 코드가 세어 판단한다:
 *   - 최근 7일 중 3일 이상이거나 수면 문제가 3일 이상이면 '몸 상태 주의' → 사고를 열기 전에 가족에게 먼저 (하루 한 번)
 *   - 급성통증 사고가 열리면 예방 에이전트가 "며칠 전부터"를 같이 보여 준다 (병원에 전할 경과)
 * 말 원문은 저장하지 않는다. 날짜·신호 종류·경로만. 진단이 아니라 경고.
 */
@Service
public class PrecursorTrend {

    public static final Set<String> CODES = Set.of("SLEEP", "HEADACHE", "DIZZY", "NAUSEA", "PAIN");
    static final Map<String, String> LABEL = Map.of("SLEEP", "수면 문제", "HEADACHE", "두통", "DIZZY", "어지러움", "NAUSEA", "메스꺼움", "PAIN", "'아파요'");
    private static final List<String> ORDER = List.of("SLEEP", "HEADACHE", "DIZZY", "NAUSEA", "PAIN");
    static final String SOURCE = "안부전화·봄이 대화·부모님 앱 몸 상태 기록 · 날짜별로 코드가 셈";
    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("M/d");

    public record Hit(LocalDate day, String code, String via) {}
    public record Summary(int days, int sleepDays, Map<String, Integer> byCode, List<String> dayList, boolean alert, String text) {}

    private final Map<Long, List<Hit>> hits = new ConcurrentHashMap<>();
    private final Map<Long, LocalDate> sentOn = new ConcurrentHashMap<>();
    private final boolean demoMode;
    /** 지어낸 값만 있는 시연 가구 (demo.parent-id) */
    static final long DEMO_SENIOR = 1;
    @Autowired(required = false) private Notifier notifier;
    @Autowired(required = false) private Profiles profiles;
    @Autowired(required = false) private CareService care;
    @Autowired private ObjectProvider<IncidentService> incidentsRef;

    public PrecursorTrend(@Value("${demo.mode:false}") boolean demoMode) {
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

    /** 지금 들은 신호를 기록하고, 기준을 넘으면 가족에게 먼저 알린다 */
    public Summary heard(long seniorId, Collection<String> codes, String via) {
        LocalDateTime now = LocalDateTime.now();
        boolean any = false;
        for (String c : codes) if (CODES.contains(c)) { record(seniorId, c, via, now); any = true; }
        Summary s = summary(seniorId);
        if (any && s.alert()) warn(seniorId, s);
        return s;
    }

    public Summary summary(long seniorId) {
        LocalDate today = LocalDate.now(), from = today.minusDays(6);
        List<Hit> week = snapshot(seniorId).stream().filter(h -> !h.day().isBefore(from) && !h.day().isAfter(today)).toList();
        int days = (int) week.stream().map(Hit::day).distinct().count();
        Map<String, Integer> byCode = new LinkedHashMap<>();
        for (String c : ORDER) {
            int n = (int) week.stream().filter(h -> h.code().equals(c)).map(Hit::day).distinct().count();
            if (n > 0) byCode.put(c, n);
        }
        int sleep = byCode.getOrDefault("SLEEP", 0);
        TreeMap<LocalDate, Set<String>> perDay = new TreeMap<>();
        week.forEach(h -> perDay.computeIfAbsent(h.day(), d -> new LinkedHashSet<>()).add(LABEL.get(h.code())));
        List<String> dayList = perDay.entrySet().stream().map(e -> e.getKey().format(MD) + " " + String.join("·", e.getValue())).toList();
        boolean alert = days >= 3 || sleep >= 3;
        String kinds = byCode.entrySet().stream().map(e -> LABEL.get(e.getKey()) + " " + e.getValue() + "일").reduce((a, b) -> a + " · " + b).orElse("");
        String text = days == 0 ? "최근 7일엔 몸 신호가 없었어요" : "최근 7일 중 " + days + "일 · " + kinds;
        return new Summary(days, sleep, byCode, dayList, alert, text);
    }

    private void warn(long seniorId, Summary s) {
        IncidentService inc = incidentsRef.getIfAvailable();
        if (inc != null && inc.openOf(seniorId).isPresent()) return;          // 이미 대응 중이면 사고 쪽이 알린다
        if (LocalDate.now().equals(sentOn.get(seniorId))) return;              // 하루 한 번
        sentOn.put(seniorId, LocalDate.now());
        String body = s.text() + " · 다음 진료 때 꼭 말씀드리고, 갑자기 심해지거나 말이 어눌하면 바로 119";
        if (care != null) try { care.note(seniorId, "예방 에이전트", "몸 상태 주의 · " + body); } catch (RuntimeException ignored) { }
        if (notifier != null && profiles != null) {
            List<Long> fam = profiles.family(seniorId).stream().map(Guardian::id).toList();
            notifier.direct(fam, profiles.senior(seniorId).name() + " · 몸 상태 주의", body, "precursor-" + seniorId,
                    Map.of("kind", "WATCH", "seniorId", String.valueOf(seniorId)));
        }
    }

    /** 예방 에이전트 도구 (급성통증): 사고 전 며칠의 경과 → 병원에 전할 것 */
    public Result plan(Incident inc) {
        Summary s = summary(inc.senior.id());
        if (s.days() == 0) return Result.of("사고 전 7일엔 기록된 몸 신호가 없어요 · 퇴원 뒤에도 이어서 지켜봐요",
                new Finding("추적 · 수면 문제·두통·어지러움·'아파요'를 날짜별로 세요 · 7일 중 3일이면 가족에게 먼저", Source.of("함께이음 전조 추적 규칙 (코드)")));
        Source src = Source.now(SOURCE + (inc.senior.id() == DEMO_SENIOR ? " (시연 예시 기록 포함)" : ""));
        List<Finding> f = new ArrayList<>();
        f.add(new Finding("며칠 전부터 · " + s.text(), src));
        f.add(new Finding("들린 날 · " + String.join(" / ", s.dayList()), src));
        f.add(new Finding("응급실·의사에게 '며칠 전부터 이랬다'고 그대로 전해 주세요 · 진단이 아니라 경과예요", Source.of("함께이음 전조 추적 규칙 (코드)")));
        return new Result("사고 전 7일 중 " + s.days() + "일 몸 신호가 있었어요 · 병원에 전할 경과로 정리했어요", f);
    }

    public void reset() { hits.clear(); sentOn.clear(); }

    public void forget(long seniorId) { hits.remove(seniorId); sentOn.remove(seniorId); }

    /** 시연 가구: 지난주 기록 예시 (날짜·종류만) */
    public void seedDemo() {   // 시연 모드와 상관없이 시연 가구에만 (실시간 병상·Gemini 는 그대로 쓰면서 예시 기록은 보이게)
        LocalDateTime now = LocalDateTime.now();
        record(DEMO_SENIOR, "SLEEP", "AI 안부전화", now.minusDays(5));
        record(DEMO_SENIOR, "SLEEP", "말벗 봄이 대화", now.minusDays(3));
        record(DEMO_SENIOR, "HEADACHE", "AI 안부전화", now.minusDays(1));
    }

    private List<Hit> snapshot(long seniorId) {
        List<Hit> l = hits.get(seniorId);
        if (l == null) return List.of();
        synchronized (l) { return new ArrayList<>(l); }
    }
}
