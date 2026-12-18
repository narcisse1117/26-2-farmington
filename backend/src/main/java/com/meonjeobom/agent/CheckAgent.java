package com.meonjeobom.agent;

import com.meonjeobom.buddy.ParentMemory;
import com.meonjeobom.care.AccidentRule;
import com.meonjeobom.care.CareService;
import com.meonjeobom.care.Weather;
import com.meonjeobom.external.VoiceCallPort;
import com.meonjeobom.external.VoiceCallPort.CallResult;
import com.meonjeobom.external.VoiceCallPort.Line;
import com.meonjeobom.external.VoiceCallPort.Script;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * AI 안부전화를 걸고 결과를 모은다.
 * 가입한 가구는 등록한 번호로, 시연 가구는 .env 의 DEMO_PARENT_PHONE 으로 건다. 통화 기록은 메모리(서버를 끄면 사라짐).
 * 통화가 끝나면 결과를 {@link CareService#callResult}로 넘긴다 → 무응답·위급이면 확인 건이 열리고 관제 대시보드에 바로 뜬다.
 * 한파·폭염 특보 날 집중 확인 가구는 특보용 대본으로 걸고, 안 받으면 {@code care.retry-minutes}분 뒤 한 번 더 건다.
 * TODO: 21시·07시 자동 발신, DB 저장
 */
@Component
public class CheckAgent {

    /** 체험 요금제 발신 시간이 적고 금액 한도 기능이 없어서, 연달아 거는 것을 막는다 */
    private static final Duration COOLDOWN = Duration.ofSeconds(60);
    private static final int KEEP = 20;

    /** 부모님 말에 이 표현이 있으면 위급으로 표시한다 (AI 판단 없이 규칙으로) */
    static final List<String> EMERGENCY_WORDS = AccidentRule.WORDS; // 관제 119 규칙과 같은 목록

    private static final Set<String> FINAL = Set.of("completed", "no-answer", "busy", "rejected", "failed", "canceled");

    private final VoiceCallPort voice;
    private final CallSummarizer summarizer;
    private final String parentPhone;
    private final CareService care;
    private final Deque<Record> records = new ConcurrentLinkedDeque<>();
    private final Map<Long, int[]> dailyCount = new ConcurrentHashMap<>(); // 부모님 → {날짜, 오늘 건 횟수}
    @Value("${care.daily-call-max:6}") private int dailyMax = 6;
    @Autowired(required = false) private com.meonjeobom.state.FamilySettings familySettings;

    // ---- 저장·복원: 서버를 다시 켜도 통화 기록이 남게 ----
    @Autowired(required = false) private com.meonjeobom.state.StateStore store;

    public record SavedCall(long seniorId, String callId, Instant startedAt, Script script, boolean retry,
                            CallResult result, CallSummarizer.CheckSummary mine, boolean summaryDone, boolean reported) {}

    /** 부모님 등록 해제: 통화 기록(전사 포함)을 지운다 */
    public void forget(long seniorId) {
        records.removeIf(r -> r.seniorId == seniorId);
        retries.remove(seniorId);
        dailyCount.remove(seniorId);
        changed();
    }

    /** 보관 기한: 오래된 통화 기록(전사 포함)을 지운다 */
    @org.springframework.scheduling.annotation.Scheduled(cron = "0 40 4 * * *")
    public void retention() {
        Instant cutoff = Instant.now().minus(Duration.ofDays(callDays));
        if (records.removeIf(r -> r.startedAt.isBefore(cutoff))) changed();
    }
    @Value("${retention.call-days:30}") private int callDays = 30;

    private void changed() {
        if (store != null) store.mark("calls", () -> records.stream()
                .map(r -> new SavedCall(r.seniorId, r.callId, r.startedAt, r.script, r.retry, r.result, r.mine, r.summaryDone, r.reported)).toList());
    }

    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    public void restore() {
        if (store == null) return;
        store.load("calls").ifPresent(node -> {
            try {
                List<SavedCall> list = store.json().convertValue(node, new com.fasterxml.jackson.core.type.TypeReference<List<SavedCall>>() {});
                for (SavedCall s : list) {
                    Record r = new Record(s.seniorId(), s.callId(), s.startedAt(), s.script(), s.retry());
                    r.result = s.result();
                    r.mine = s.mine();
                    r.summaryDone = s.summaryDone();
                    r.summarized = s.summaryDone();
                    r.reported = s.reported();
                    records.addLast(r);
                }
            } catch (RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(CheckAgent.class).warn("저장해 둔 통화 기록을 되살리지 못함: {}", e.toString());
            }
        });
    }
    /** 무응답 뒤 다시 걸기 (0이면 안 함). 다시 걸 때도 발신 시간이 든다 */
    private final int retryMinutes;
    /** 가구 → 다시 걸 시각 */
    private final Map<Long, Instant> retries = new ConcurrentHashMap<>();

    public CheckAgent(VoiceCallPort voice, CallSummarizer summarizer, String parentPhone, CareService care) {
        this(voice, summarizer, parentPhone, care, 10);
    }

    @Autowired
    public CheckAgent(VoiceCallPort voice, CallSummarizer summarizer, @Value("${demo.parent-phone:}") String parentPhone,
                      CareService care, @Value("${care.retry-minutes:10}") int retryMinutes) {
        this.voice = voice;
        this.summarizer = summarizer;
        this.parentPhone = parentPhone;
        this.care = care;
        this.retryMinutes = retryMinutes;
    }

    /** 말벗 봄이와 같이 쓰는 '최근 이야기'. 테스트처럼 없으면 이어 묻기 없이 건다 */
    private volatile ParentMemory memory;

    @Autowired(required = false)
    public void setMemory(ParentMemory memory) { this.memory = memory; }

    /** 부모님께 지금 안부전화를 건다 */
    public synchronized CallView call(long seniorId) {
        retries.remove(seniorId); // 직접 걸면 예약된 다시 걸기는 취소
        return start(seniorId, false);
    }

    private synchronized CallView start(long seniorId, boolean retry) {
        // 가입한 가구는 등록한 번호로, 시연 가구는 시연 번호(DEMO_PARENT_PHONE)로 건다
        String to = care.phoneOf(seniorId).orElse(parentPhone);
        if (!voice.ready() || to.isBlank()) {
            throw new NotReady("전화 설정이 비어 있습니다 (.env 의 KAT_*, DEMO_PARENT_PHONE)");
        }
        // 같은 부모님께 연달아 거는 것만 막는다 (다른 가구는 각자 건다)
        Record last = records.stream().filter(r -> r.seniorId == seniorId && !r.callId.startsWith("demo-")).findFirst().orElse(null);
        if (last != null && Duration.between(last.startedAt, Instant.now()).compareTo(COOLDOWN) < 0) {
            throw new TooSoon("방금 전화를 걸었어요. 1분 뒤에 다시 걸 수 있어요.");
        }
        // 하루에 걸 수 있는 횟수 (발신 요금·어르신 부담). 자동·다시 걸기 포함
        java.time.LocalDate today = java.time.LocalDate.now();
        int[] day = dailyCount.compute(seniorId, (k, v) -> v == null || v[0] != today.toEpochDay() ? new int[]{(int) today.toEpochDay(), 0} : v);
        if (dailyMax > 0 && day[1] >= dailyMax) throw new TooSoon("오늘은 " + dailyMax + "번 걸어서 더 걸 수 없어요. 내일 다시 걸 수 있어요.");
        Script script = script(seniorId);
        // 봄이 대화·지난 통화에서 이어 물어볼 것이 있으면 이 통화에만 안내로 붙인다
        ParentMemory m = memory;
        String brief = m == null ? null : m.callBrief(seniorId);
        String callId = brief == null ? voice.startCall(to, script) : voice.startCall(to, script, brief);
        Record r = new Record(seniorId, callId, Instant.now(), script, retry);
        day[1]++;
        records.addFirst(r);
        while (records.size() > KEEP) records.pollLast();
        changed();
        return r.view();
    }

    /**
     * 시연 통화: 실제로 걸지 않고 관제 '부모님 말 넣기'·시연 재생의 통화 단계에서 들은 말을 통화 기록으로 남긴다.
     * 위험 판단과 사고 열기는 이미 안부전화 에이전트가 했으므로 관제로 다시 넘기지 않는다 (reported). 횟수·1분 간격에도 넣지 않는다.
     */
    public CallView recordDemo(long seniorId, String parentSaid, String core, List<String> followUps) {
        Record r = new Record(seniorId, "demo-" + System.currentTimeMillis(), Instant.now(), Script.NORMAL, false);
        r.result = new CallResult(r.callId, "completed", 95, null,
                List.of(new Line("speaker_0", "어머니, 함께이음 안부전화예요. 오늘 몸은 좀 어떠세요?"), new Line("speaker_1", parentSaid)),
                new VoiceCallPort.Summary(core, followUps, null));
        r.summarized = true;
        r.summaryDone = true;
        r.reported = true;
        records.addFirst(r);
        while (records.size() > KEEP) records.pollLast();
        changed();
        return r.view();
    }

    /** 최근 통화 (최신순). 끝나지 않았거나 요약이 아직인 통화는 통화사에 다시 물어본다 */
    public List<CallView> recent(long seniorId) {
        List<CallView> out = new ArrayList<>();
        for (Record r : records) {
            if (r.seniorId != seniorId) continue;
            if (!r.done()) {
                try { r.result = voice.fetch(r.callId); } catch (RuntimeException ignored) { /* 다음 조회 때 다시 */ }
                summarizeOnce(r);
            }
            out.add(r.view());
        }
        return out;
    }

    /**
     * 앱이 통화 기록을 열지 않아도 결과가 관제로 가도록 5초마다 끝나지 않은 통화를 확인한다.
     * - 안 받음·거절 등: 바로 무응답으로 넘김
     * - 받은 통화: 부모님 말에 위급 표현이 있으면 요약을 기다리지 않고 바로 넘김 (119 규칙이 먼저),
     *   아니면 요약까지 끝난 뒤 넘김 (살펴볼 점 = followUps)
     */
    @Scheduled(fixedDelay = 5_000)
    void poll() {
        retryDue();
        for (Record r : records) {
            if (r.reported) continue;
            if (!r.done()) {
                try { r.result = voice.fetch(r.callId); } catch (RuntimeException ignored) { continue; }
                summarizeOnce(r);
            }
            report(r);
        }
        if (records.stream().anyMatch(r -> !r.reported)) changed(); // 아직 끝나지 않은 통화가 있을 때만 저장
    }

    private void report(Record r) {
        CallResult res = r.result;
        if (r.reported || res == null || !FINAL.contains(res.status())) return;
        CallView v = r.view();
        boolean answered = "completed".equals(res.status());
        if (answered && !v.emergency() && !v.done()) return; // 요약을 더 기다린다
        r.reported = true;
        // 규칙은 부모님 말만 본다 (AI의 "넘어지신 적 있으세요?" 같은 질문에 걸리지 않게)
        String parentSaid = String.join(" ", v.transcript().stream().filter(l -> "부모님".equals(l.who())).map(CallView.Line::text).toList());
        String summary = answered ? v.summary() : v.statusLabel();
        try {
            care.callResult(r.seniorId, answered, parentSaid, summary, answered ? v.followUps() : List.of());
        } catch (RuntimeException e) {
            r.reported = false; // 다음 확인 때 다시
            return;
        }
        // 봄이가 이어서 말할 수 있게 통화 요약을 '최근 이야기'에 적는다
        ParentMemory m = memory;
        if (answered && m != null) m.add(r.seniorId, ParentMemory.Source.CALL, summary, v.followUps());
        // 대응 규칙: 특보 날 집중 확인 가구가 안 받으면 한 번 더 건다 (다시 건 전화는 또 걸지 않음)
        // 가족이 설정에서 '안 받으면 다시 걸기'를 정했으면 평소에도 그 값으로 (0 이면 안 함)
        Integer family = familySettings == null ? null : familySettings.retryMinutes(r.seniorId);
        int rm = family != null ? family : retryMinutes;
        if (!answered && !r.retry && rm > 0 && (family != null || care.focus(r.seniorId))) {
            retries.put(r.seniorId, Instant.now().plus(Duration.ofMinutes(rm)));
            care.note(r.seniorId, "대응", (family != null ? "가족 설정" : care.weather().title() + " 집중 확인") + " → " + rm + "분 뒤 다시 걸기");
        }
    }

    private void retryDue() {
        Instant now = Instant.now();
        retries.forEach((id, at) -> {
            if (at.isAfter(now) || !retries.remove(id, at)) return;
            try {
                start(id, true);
                care.note(id, "AI 안부전화", "다시 거는 중");
            } catch (RuntimeException e) {
                care.note(id, "대응", "다시 걸기 실패 · " + e.getMessage());
            }
        });
    }

    /** 특보 중 집중 확인 가구면 특보용 대본 */
    private Script script(long seniorId) {
        if (!care.focus(seniorId)) return Script.NORMAL;
        return care.weather().kind() == Weather.Kind.HEAT ? Script.HEAT : Script.COLD;
    }

    /** 대화 기록이 생기면 한 번만 항목별 요약을 만든다 (Gemini 키가 없으면 건너뜀) */
    private void summarizeOnce(Record r) {
        CallResult res = r.result;
        if (r.summarized || res == null || res.transcript() == null) return;
        r.summarized = true;
        if (!summarizer.ready()) { r.summaryDone = true; return; }
        // 몇 초 걸리므로 앱 요청을 붙잡지 않고 뒤에서 만든다
        CompletableFuture.runAsync(() -> {
            try { r.mine = summarizer.summarize(r.lines(), r.script); } finally { r.summaryDone = true; changed(); }
        });
    }

    // ---- 내부 ----

    private static final class Record {
        final long seniorId;
        final String callId;
        final Instant startedAt;
        final Script script;
        final boolean retry;           // 무응답 뒤 다시 건 전화인지
        volatile CallResult result;
        volatile boolean summarized;   // 요약을 시작했는지
        volatile boolean summaryDone;  // 요약이 끝났는지 (실패 포함)
        volatile CallSummarizer.CheckSummary mine;
        volatile boolean reported;     // 관제(CareService)로 넘겼는지

        Record(long seniorId, String callId, Instant startedAt, Script script, boolean retry) {
            this.seniorId = seniorId;
            this.callId = callId;
            this.startedAt = startedAt;
            this.script = script;
            this.retry = retry;
        }

        /** 더 물어볼 것이 없는지: 안 받은 통화이거나, 받은 통화의 기록·요약이 다 왔을 때 */
        boolean done() {
            if (result == null || !FINAL.contains(result.status())) return false;
            if (!"completed".equals(result.status())) return true;
            // 요약이 끝내 안 오는 경우(부가서비스 꺼짐 등) 10분 뒤에는 그만 물어본다
            if (Duration.between(startedAt, Instant.now()).toMinutes() >= 10) return true;
            // 우리 요약이 있거나, 없으면 통화사 기본 요약이 올 때까지 기다린다
            return result.transcript() != null && summaryDone && (mine != null || result.summary() != null);
        }

        /** 통화사 화자(speaker_0 등)를 AI/부모님으로. AI가 먼저 인사하므로 첫 화자가 AI다 */
        List<CallView.Line> lines() {
            List<CallView.Line> out = new ArrayList<>();
            CallResult res = result;
            if (res == null || res.transcript() == null || res.transcript().isEmpty()) return out;
            String ai = res.transcript().get(0).speaker();
            for (Line l : res.transcript()) out.add(new CallView.Line(l.speaker().equals(ai) ? "AI" : "부모님", l.text()));
            return out;
        }

        CallView view() {
            CallResult res = result;
            String status = res == null ? "queued" : res.status();
            List<CallView.Line> lines = lines();
            List<String> found = new ArrayList<>();
            for (CallView.Line l : lines) {
                if (!"부모님".equals(l.who())) continue;
                AccidentRule.match(l.text()).filter(w -> !found.contains(w)).ifPresent(found::add);
            }
            var kat = res == null ? null : res.summary();
            var m = mine;
            String summary = m != null ? m.oneLine() : kat == null ? null : kat.core();
            List<String> followUps = m != null ? m.concerns() : kat == null ? List.of() : kat.followUps();
            return new CallView(
                    callId,
                    startedAt.toString(),
                    status,
                    LABELS.getOrDefault(status, status),
                    res == null ? null : res.durationSec(),
                    m == null ? List.of() : m.items(),
                    summary,
                    followUps == null ? List.of() : followUps,
                    kat == null ? null : kat.sentiment(),
                    !found.isEmpty(),
                    found,
                    lines,
                    done(),
                    script.label,
                    retry);
        }
    }

    private static final Map<String, String> LABELS = Map.of(
            "queued", "거는 중",
            "ringing", "벨 울리는 중",
            "in-progress", "통화 중",
            "completed", "통화 완료",
            "no-answer", "안 받음",
            "busy", "통화 중이라 못 받음",
            "rejected", "거절",
            "failed", "연결 실패",
            "canceled", "취소");

    /** 자녀 앱에 보내는 통화 한 건 */
    public record CallView(
            String callId,
            String startedAt,
            String status,
            String statusLabel,
            Integer durationSec,
            List<Item> items,      // 기상·컨디션·식사·약·난방(폭염 날은 더위 대비)·내일 계획 (Gemini 요약이 없으면 빈 목록)
            String summary,
            List<String> followUps,
            String sentiment,
            boolean emergency,
            List<String> emergencyWords,
            List<Line> transcript,
            boolean done,
            String script,         // "한파 대본" · "폭염 대본" · 평소면 null
            boolean retry) {       // 무응답 뒤 다시 건 전화
        public record Line(String who, String text) {}
        public record Item(String label, String value) {}
    }

    public static class NotReady extends RuntimeException { NotReady(String m) { super(m); } }
    public static class TooSoon extends RuntimeException { TooSoon(String m) { super(m); } }
}
