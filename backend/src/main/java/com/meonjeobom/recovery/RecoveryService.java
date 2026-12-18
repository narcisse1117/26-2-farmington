package com.meonjeobom.recovery;

import com.fasterxml.jackson.core.type.TypeReference;
import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.IncidentService;
import com.meonjeobom.incident.Model.Guardian;
import com.meonjeobom.incident.Model.Health;
import com.meonjeobom.incident.data.Profiles;
import com.meonjeobom.push.Notifier;
import com.meonjeobom.state.StateStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 치료·회복 + 예방 연계: 부모님 '오늘 할 일'(약 먹었어요·몸 상태·재활 운동)을 날마다 모으고,
 * 예방 에이전트 몫으로 7일 회복 경과 리포트를 만든다. 숫자는 모두 코드가 센다.
 * '아파요'는 바로 가족에게 알리고, 진행 중인 사고가 있으면 그 기록에도 남긴다.
 * 약·몸 상태는 건강 정보라 '약·지병' 공유를 켰을 때만 자녀가 본다. 60일이 지나면 지운다.
 */
@Service
public class RecoveryService {
    public static final List<String> FEELS = List.of("좋아요", "보통", "아파요");
    static final int KEEP_DAYS = 60;

    /** 하루 기록 */
    public record Day(Set<String> meds, String feel, boolean exercise, LocalDateTime updatedAt) {
        static Day empty() { return new Day(Set.of(), null, false, null); }
    }

    /** 부모님 '오늘 할 일' 화면 */
    /** schedule: 때(아침·점심·저녁·자기 전·시간 미정)별 약. 먹었어요는 medicines 의 원래 이름으로 보낸다 */
    public record Today(LocalDate date, List<String> medicines, Set<String> medsTaken, String feel, boolean exercise, boolean recovering,
                        Map<String, List<String>> schedule) {}

    public record DayRow(LocalDate date, int medsTaken, int medsTotal, String feel, boolean exercise, boolean recorded) {}

    /** 자녀 '회복' 탭의 회복 경과 리포트 */
    public record Report(LocalDate from, LocalDate to, int medsTaken, int medsExpected, int adherence, Map<String, Integer> feel,
                         int exerciseDays, int recordedDays, List<DayRow> days, List<String> flags, String headline, String source) {}

    private final Map<Long, Map<LocalDate, Day>> log = new ConcurrentHashMap<>();
    private final Profiles profiles;
    private final IncidentService incidents;
    private final Notifier notifier;
    @Autowired(required = false) private StateStore store;

    @org.springframework.beans.factory.annotation.Autowired(required = false) @Lazy private com.meonjeobom.incident.PrecursorTrend precursor;

    public RecoveryService(Profiles profiles, @Lazy IncidentService incidents, Notifier notifier) {
        this.profiles = profiles;
        this.incidents = incidents;
        this.notifier = notifier;
    }

    // ---------- 부모님 ----------

    public Today today(long seniorId) {
        Day d = day(seniorId, LocalDate.now());
        boolean recovering = incidents.openOf(seniorId).isPresent();
        List<String> meds = medicines(seniorId);
        // 때별로 원래 이름을 묶는다 (부모님이 '먹었어요'를 누르면 원래 이름으로 기록)
        Map<String, List<String>> schedule = new LinkedHashMap<>();
        com.meonjeobom.medication.Medications.SLOTS.forEach(s -> schedule.put(s, new ArrayList<>()));
        for (String m : meds) com.meonjeobom.medication.Medications.schedule(List.of(m)).forEach((slot, l) -> { if (!l.isEmpty()) schedule.get(slot).add(m); });
        schedule.values().removeIf(List::isEmpty);
        return new Today(LocalDate.now(), meds, d.meds(), d.feel(), d.exercise(), recovering, schedule);
    }

    /** kind: MED(value=약 이름, done=먹었음/취소) · FEEL(value=좋아요·보통·아파요) · EXERCISE(done) */
    public Today record(long seniorId, String kind, String value, boolean done) {
        record(seniorId, LocalDate.now(), kind, value, done);
        return today(seniorId);
    }

    public synchronized void record(long seniorId, LocalDate date, String kind, String value, boolean done) {
        Day d = day(seniorId, date);
        Day next = switch (kind == null ? "" : kind) {
            case "MED" -> {
                if (value == null || !medicines(seniorId).contains(value)) throw new CareException("등록된 약이 아니에요");
                Set<String> m = new LinkedHashSet<>(d.meds());
                if (done) m.add(value); else m.remove(value);
                yield new Day(Set.copyOf(m), d.feel(), d.exercise(), LocalDateTime.now());
            }
            case "FEEL" -> {
                if (!FEELS.contains(value)) throw new CareException("몸 상태는 좋아요·보통·아파요 중 하나예요");
                yield new Day(d.meds(), value, d.exercise(), LocalDateTime.now());
            }
            case "EXERCISE" -> new Day(d.meds(), d.feel(), done, LocalDateTime.now());
            default -> throw new CareException("기록 종류는 MED·FEEL·EXERCISE 예요");
        };
        log.computeIfAbsent(seniorId, k -> new ConcurrentHashMap<>()).put(date, next);
        changed();
        if ("FEEL".equals(kind) && "아파요".equals(value) && date.equals(LocalDate.now()) && !"아파요".equals(d.feel())) {
            painAlert(seniorId);
            // '아파요'도 통증 전조로 날짜별로 센다 (계획서 표 8 ② 예방)
            if (precursor != null) precursor.record(seniorId, "PAIN", "부모님 앱", LocalDateTime.now());
        }
    }

    /** 예방 에이전트: '아파요'는 기다리지 않고 가족 모두에게. 진행 중인 사고가 있으면 그 기록에도 */
    void painAlert(long seniorId) {
        String senior = profiles.senior(seniorId).name();
        String body = senior + "이 오늘 몸 상태를 '아파요'로 누르셨어요. 전화해 보세요";
        List<Long> family = profiles.family(seniorId).stream().map(Guardian::id).toList();
        notifier.direct(family, senior + " · 회복 기록", body, "recovery-" + seniorId, Map.of("kind", "RECOVERY", "seniorId", String.valueOf(seniorId)));
        incidents.openOf(seniorId).ifPresent(inc -> {
            incidents.agentSay(inc.id, "PREVENT", "회복 기록: 오늘 '아파요'를 누르셨어요 · 가족에게 알렸어요");
            // 어제도 '아파요'였으면 예방 에이전트가 PAIN 을 낸다 → 치료·회복·중재가 사람 없이 다시 움직인다
            Day y = log.getOrDefault(seniorId, Map.of()).get(LocalDate.now().minusDays(1));
            if (y != null && "아파요".equals(y.feel()))
                incidents.agentEvent(inc.id, com.meonjeobom.incident.Model.AgentKind.PREVENT, "PAIN", "'아파요'가 2일 이어졌어요");
        });
    }

    // ---------- 자녀: 회복 경과 리포트 ----------

    public Report report(long seniorId, int days) {
        if (!profiles.consent(seniorId).health()) throw new CareException("어머님이 약·지병 공유에 동의하지 않으셨어요");
        int n = Math.max(1, Math.min(days, 30));
        LocalDate to = LocalDate.now(), from = to.minusDays(n - 1L);
        int total = medicines(seniorId).size();
        List<DayRow> rows = new ArrayList<>();
        Map<String, Integer> feel = new LinkedHashMap<>();
        FEELS.forEach(f -> feel.put(f, 0));
        int taken = 0, exercise = 0, recorded = 0, noMedDays = 0, painStreak = 0, maxPainStreak = 0;
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            Day day = day(seniorId, d);
            boolean any = day.updatedAt() != null;
            int t = (int) day.meds().stream().filter(medicines(seniorId)::contains).count();
            rows.add(new DayRow(d, t, total, day.feel(), day.exercise(), any));
            taken += t;
            if (day.exercise()) exercise++;
            if (any) recorded++;
            if (day.feel() != null) feel.merge(day.feel(), 1, Integer::sum);
            if (total > 0 && any && t == 0) noMedDays++;
            painStreak = "아파요".equals(day.feel()) ? painStreak + 1 : 0;
            maxPainStreak = Math.max(maxPainStreak, painStreak);
        }
        int expected = total * n;
        int adherence = expected == 0 ? 0 : (int) Math.round(taken * 100.0 / expected);
        List<String> flags = new ArrayList<>();
        if (noMedDays > 0) flags.add("약을 하나도 안 드신 날 " + noMedDays + "일");
        if (maxPainStreak >= 2) flags.add("'아파요'가 " + maxPainStreak + "일 이어졌어요 · 외래 때 꼭 말씀드리기");
        if (recorded < n) flags.add("기록이 없는 날 " + (n - recorded) + "일");
        String headline = recorded == 0 ? "아직 어머님 기록이 없어요. 부모님 앱 '오늘 할 일'에서 누르시면 여기에 모여요"
                : "최근 " + n + "일 약 " + adherence + "% 드셨고, 몸 상태는 좋아요 " + feel.get("좋아요") + "일 · 보통 " + feel.get("보통")
                + "일 · 아파요 " + feel.get("아파요") + "일이에요";
        return new Report(from, to, taken, expected, adherence, feel, exercise, recorded, rows, flags, headline,
                "부모님 앱 '오늘 할 일' 기록 · 진단이 아닌 참고 자료");
    }

    /** 예방 에이전트: 매주 월요일 아침, 지난 7일 기록이 있는 부모님의 회복 경과를 가족에게 */
    @Scheduled(cron = "0 7 9 * * MON")
    public void weekly() {
        for (Long sid : List.copyOf(log.keySet())) {
            try {
                if (!profiles.consent(sid).health()) continue;
                Report r = report(sid, 7);
                if (r.recordedDays() == 0) continue;
                notifier.direct(profiles.family(sid).stream().map(Guardian::id).toList(), profiles.senior(sid).name() + " · 주간 회복 경과",
                        r.headline(), "recovery-" + sid, Map.of("kind", "RECOVERY", "seniorId", String.valueOf(sid)));
            } catch (RuntimeException ignored) { /* 없는 부모님 등 */ }
        }
    }

    // ---------- 저장 · 정리 ----------

    public void forget(long seniorId) {
        if (log.remove(seniorId) != null) changed();
    }

    @Scheduled(cron = "0 50 4 * * *")
    public void retention() {
        LocalDate cut = LocalDate.now().minusDays(KEEP_DAYS);
        boolean removed = false;
        for (Map<LocalDate, Day> m : log.values()) removed |= m.keySet().removeIf(d -> d.isBefore(cut));
        if (removed) changed();
    }

    private void changed() {
        if (store != null) store.mark("recovery", () -> {
            Map<Long, Map<LocalDate, Day>> copy = new HashMap<>();
            log.forEach((k, v) -> copy.put(k, Map.copyOf(v)));
            return copy;
        });
    }

    @EventListener(ApplicationReadyEvent.class)
    public void restore() {
        if (store == null) return;
        store.load("recovery").ifPresent(n -> {
            try {
                store.json().convertValue(n, new TypeReference<Map<Long, Map<LocalDate, Day>>>() {}).forEach((k, v) -> log.put(k, new ConcurrentHashMap<>(v)));
            } catch (RuntimeException e) { /* 모양이 바뀐 옛 저장분이면 새로 시작 (서버는 뜬다) */ }
        });
    }

    private Day day(long seniorId, LocalDate date) {
        return log.getOrDefault(seniorId, Map.of()).getOrDefault(date, Day.empty());
    }

    /** 자녀가 넣은 약 목록 (부모님 본인 화면이라 동의와 상관없이 쓴다) */
    private List<String> medicines(long seniorId) {
        Health h = profiles.healthRaw(seniorId);
        return h == null || h.medicines() == null ? List.of() : h.medicines();
    }
}
