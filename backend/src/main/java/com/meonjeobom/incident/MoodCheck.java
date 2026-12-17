package com.meonjeobom.incident;

import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.data.Profiles;
import com.meonjeobom.push.Notifier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 안전실종 치료·회복 (계획서 표 8 ④ "실종 경험 뒤 트라우마 치료를 위한 지역사회 심리 상담 연계")의 마음 체크.
 *
 * 찾은 뒤 2주 동안 말벗 봄이가 하루 한 번 평소 안부처럼 묻는다 (잠 · 식사 · 기분). 그날 일은 묻지 않는다 (다시 떠올리게 하지 않게).
 * 답은 '좋아요 · 그저 그래요 · 힘들어요' 셋으로 코드가 나눈다. 최근 답 중 힘든 날이 2일이면 치료·회복 에이전트가
 * 가족에게 "구 정신건강복지센터 상담 연결을 권해요"라고 한 번 알린다. 진단이 아니다.
 * 자녀에게 가는 건 횟수뿐이고, 안부 요약 동의가 꺼져 있으면 자녀에게 보내지 않고 봄이가 어르신께 직접 상담을 권한다.
 */
@Service
public class MoodCheck {

    public enum Kind { SLEEP, MEAL, MOOD }
    public enum Feel { GOOD, SOSO, HARD }
    public record Answer(LocalDate day, Kind kind, Feel feel) {}
    public record Question(Kind kind, String text, List<String> quick) {}
    public record Status(boolean active, long incidentId, int day, int days, int answered, int hard, boolean alerted, String center) {}

    static final int DAYS = 14;
    static final int HARD_DAYS = 2;
    private static final List<Question> QUESTIONS = List.of(
            new Question(Kind.SLEEP, "어젯밤 잠은 잘 주무셨어요?", List.of("잘 잤어요", "그저 그래요", "잘 못 잤어요")),
            new Question(Kind.MEAL, "오늘 식사는 맛있게 하셨어요?", List.of("잘 먹었어요", "그저 그래요", "입맛이 없어요")),
            new Question(Kind.MOOD, "요즘 기분은 좀 어떠세요?", List.of("좋아요", "그저 그래요", "마음이 힘들어요")));

    private static final class State {
        final long incidentId;
        final String center;
        LocalDate start;
        final List<Answer> answers = new ArrayList<>();
        LocalDate askedOn;
        Kind pending;
        boolean alerted;
        State(long incidentId, String center, LocalDate start) { this.incidentId = incidentId; this.center = center; this.start = start; }
    }

    private final Profiles profiles;
    @Autowired(required = false) private Notifier notifier;
    @Autowired private ObjectProvider<IncidentService> incidentsRef;
    private final Map<Long, State> states = new ConcurrentHashMap<>();

    public MoodCheck(Profiles profiles) { this.profiles = profiles; }

    /** 치료·회복 에이전트가 찾은 뒤 켠다 (같은 사고면 한 번만) */
    public void start(long seniorId, long incidentId, String center) {
        State s = states.get(seniorId);
        if (s != null && s.incidentId == incidentId) return;
        states.put(seniorId, new State(incidentId, center, LocalDate.now()));
    }

    /** 말벗을 열 때: 오늘 아직 안 물었으면 오늘의 질문 (없으면 null) */
    public synchronized Question today(long seniorId) {
        State s = live(seniorId);
        if (s == null || LocalDate.now().equals(s.askedOn)) return null;
        Question q = QUESTIONS.get((int) (dayOf(s) % QUESTIONS.size()));
        s.askedOn = LocalDate.now();
        s.pending = q.kind();
        return q;
    }

    public boolean waiting(long seniorId) { State s = live(seniorId); return s != null && s.pending != null; }

    /** 어르신 답 → 봄이 답. 기다리는 질문이 없으면 null */
    public synchronized String answer(long seniorId, String said) {
        State s = live(seniorId);
        if (s == null || s.pending == null) return null;
        Kind kind = s.pending;
        s.pending = null;
        Feel feel = feel(said);
        s.answers.removeIf(a -> a.day().equals(LocalDate.now()));
        s.answers.add(new Answer(LocalDate.now(), kind, feel));
        String reply = switch (feel) {
            case GOOD -> kind == Kind.SLEEP ? "푹 주무셨다니 다행이에요." : kind == Kind.MEAL ? "잘 드셨다니 좋네요." : "그 말씀 들으니 봄이도 기뻐요.";
            case SOSO -> "그러셨군요. 오늘은 따뜻한 차 한잔 하시면서 쉬엄쉬엄 지내세요.";
            case HARD -> "많이 힘드셨겠어요. 말씀해 주셔서 고마워요.";
        };
        if (feel == Feel.HARD) reply += check(seniorId, s);
        return reply;
    }

    /** 최근 답에서 힘든 날이 기준을 넘으면 가족에게 한 번 알린다. 동의가 없으면 어르신께 직접 권하는 말을 돌려준다 */
    private String check(long seniorId, State s) {
        long hard = recent(s).stream().filter(a -> a.feel() == Feel.HARD).count();
        if (hard < HARD_DAYS || s.alerted) return "";
        s.alerted = true;
        String where = s.center == null ? "구 정신건강복지센터" : s.center;
        if (!profiles.consent(seniorId).callSummary())
            return " 마음이 계속 무거우시면 " + where + "에서 무료로 이야기를 들어 드려요. 전화 한 통이면 돼요.";
        IncidentService incidents = incidentsRef.getIfAvailable();
        if (incidents != null) {
            String text = "마음 체크 · 최근 " + recent(s).size() + "번 중 힘들다고 하신 날 " + hard + "일 · " + where + " 상담 연결을 권해요 (진단 아님)";
            incidents.agentSay(s.incidentId, AgentKind.CARE.name(), text);
            if (notifier != null) {
                List<Long> fam = profiles.family(seniorId).stream().map(Guardian::id).toList();
                notifier.direct(fam, profiles.senior(seniorId).name() + " · 마음 돌봄", "말벗 안부에서 힘들다고 하신 날이 " + hard + "일이에요 · " + where + " 상담 연결을 권해요",
                        "mood-" + seniorId, Map.of("kind", "INCIDENT", "incidentId", String.valueOf(s.incidentId)));
            }
        }
        return " 자녀분들께도 살펴봐 달라고 말씀드릴게요.";
    }

    public Status status(long seniorId) {
        State s = live(seniorId);
        if (s == null) return new Status(false, 0, 0, DAYS, 0, 0, false, null);
        return new Status(true, s.incidentId, (int) dayOf(s) + 1, DAYS, s.answers.size(),
                (int) s.answers.stream().filter(a -> a.feel() == Feel.HARD).count(), s.alerted, s.center);
    }

    /** 시연: 하루가 지난 것처럼 (시작일과 답한 날을 하루씩 앞으로) */
    public synchronized boolean demoNextDay(long seniorId) {
        State s = states.get(seniorId);
        if (s == null) return false;
        s.start = s.start.minusDays(1);
        List<Answer> moved = s.answers.stream().map(a -> new Answer(a.day().minusDays(1), a.kind(), a.feel())).toList();
        s.answers.clear();
        s.answers.addAll(moved);
        if (s.askedOn != null) s.askedOn = s.askedOn.minusDays(1);
        s.pending = null;
        return true;
    }

    public void reset() { states.clear(); }

    // ---------- 내부 ----------

    private State live(long seniorId) {
        State s = states.get(seniorId);
        if (s == null) return null;
        if (dayOf(s) >= DAYS) { states.remove(seniorId); return null; }
        return s;
    }

    private static long dayOf(State s) { return java.time.temporal.ChronoUnit.DAYS.between(s.start, LocalDate.now()); }

    /** 최근 4번의 답 */
    private static List<Answer> recent(State s) { return s.answers.subList(Math.max(0, s.answers.size() - 4), s.answers.size()); }

    /** 버튼 글자 그대로면 바로, 직접 쓴 말이면 낱말로 (모르면 그저 그래요) */
    static Feel feel(String said) {
        String t = said == null ? "" : said.replace(" ", "");
        if (has(t, "못잤", "못자", "안오", "깼", "입맛이없", "못먹", "안먹", "힘들", "무서", "우울", "슬퍼", "괴로", "답답", "안좋"))
            return Feel.HARD;
        if (has(t, "그저", "그냥", "보통", "그럭저럭", "별로")) return Feel.SOSO;
        if (has(t, "잘잤", "푹", "잘먹", "맛있", "좋아", "괜찮", "좋았")) return Feel.GOOD;
        return Feel.SOSO;
    }

    private static boolean has(String s, String... keys) { for (String k : keys) if (s.contains(k)) return true; return false; }
}
