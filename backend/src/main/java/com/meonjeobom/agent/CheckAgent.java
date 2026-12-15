package com.meonjeobom.agent;

import com.meonjeobom.care.AccidentRule;
import com.meonjeobom.care.CareService;
import com.meonjeobom.external.VoiceCallPort;
import com.meonjeobom.external.VoiceCallPort.CallResult;
import com.meonjeobom.external.VoiceCallPort.Line;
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
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * AI 안부전화를 걸고 결과를 모은다.
 * 지금은 시연용: 부모님 1명(.env 의 DEMO_PARENT_PHONE), 기록은 메모리(서버를 끄면 사라짐).
 * 통화가 끝나면 결과를 {@link CareService#callResult}로 넘긴다 → 무응답·위급이면 확인 건이 열리고 관제 대시보드에 바로 뜬다.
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

    public CheckAgent(VoiceCallPort voice, CallSummarizer summarizer, @Value("${demo.parent-phone:}") String parentPhone,
                      CareService care) {
        this.voice = voice;
        this.summarizer = summarizer;
        this.parentPhone = parentPhone;
        this.care = care;
    }

    /** 부모님께 지금 안부전화를 건다 */
    public synchronized CallView call(long seniorId) {
        if (!voice.ready() || parentPhone.isBlank()) {
            throw new NotReady("전화 설정이 비어 있습니다 (.env 의 KAT_*, DEMO_PARENT_PHONE)");
        }
        Record last = records.peekFirst();
        if (last != null && Duration.between(last.startedAt, Instant.now()).compareTo(COOLDOWN) < 0) {
            throw new TooSoon("방금 전화를 걸었어요. 1분 뒤에 다시 걸 수 있어요.");
        }
        String callId = voice.startCall(parentPhone);
        Record r = new Record(seniorId, callId, Instant.now());
        records.addFirst(r);
        while (records.size() > KEEP) records.pollLast();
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
        for (Record r : records) {
            if (r.reported) continue;
            if (!r.done()) {
                try { r.result = voice.fetch(r.callId); } catch (RuntimeException ignored) { continue; }
                summarizeOnce(r);
            }
            report(r);
        }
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
        }
    }

    /** 대화 기록이 생기면 한 번만 항목별 요약을 만든다 (Claude 키가 없으면 건너뜀) */
    private void summarizeOnce(Record r) {
        CallResult res = r.result;
        if (r.summarized || res == null || res.transcript() == null) return;
        r.summarized = true;
        if (!summarizer.ready()) { r.summaryDone = true; return; }
        // 몇 초 걸리므로 앱 요청을 붙잡지 않고 뒤에서 만든다
        CompletableFuture.runAsync(() -> {
            try { r.mine = summarizer.summarize(r.lines()); } finally { r.summaryDone = true; }
        });
    }

    // ---- 내부 ----

    private static final class Record {
        final long seniorId;
        final String callId;
        final Instant startedAt;
        volatile CallResult result;
        volatile boolean summarized;   // 요약을 시작했는지
        volatile boolean summaryDone;  // 요약이 끝났는지 (실패 포함)
        volatile CallSummarizer.CheckSummary mine;
        volatile boolean reported;     // 관제(CareService)로 넘겼는지

        Record(long seniorId, String callId, Instant startedAt) {
            this.seniorId = seniorId;
            this.callId = callId;
            this.startedAt = startedAt;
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
                    done());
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
            List<Item> items,      // 기상·컨디션·식사·약·난방·내일 계획 (Claude 요약이 없으면 빈 목록)
            String summary,
            List<String> followUps,
            String sentiment,
            boolean emergency,
            List<String> emergencyWords,
            List<Line> transcript,
            boolean done) {
        public record Line(String who, String text) {}
        public record Item(String label, String value) {}
    }

    public static class NotReady extends RuntimeException { NotReady(String m) { super(m); } }
    public static class TooSoon extends RuntimeException { TooSoon(String m) { super(m); } }
}
