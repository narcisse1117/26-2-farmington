package com.meonjeobom.api;

import com.meonjeobom.agent.CheckAgent;
import com.meonjeobom.agent.CheckAgent.CallView;
import com.meonjeobom.care.CareService;
import com.meonjeobom.care.FamilyAnswer;
import com.meonjeobom.care.TimelineEntry;
import com.meonjeobom.care.Views;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 자녀 앱 */
@RestController
@RequestMapping("/api/guardian")
@RequiredArgsConstructor
public class GuardianController {
    private final CareService care;
    private final CheckAgent checkAgent;
    private final com.meonjeobom.incident.data.Profiles profiles;
    private final com.meonjeobom.buddy.BuddyService buddy;

    /** 말벗 봄이가 전한 말 (최신순). 부모님이 '전해 줘'라고 하신 말, 긴급, 동의가 있을 때의 관찰 */
    @GetMapping("/parents/{seniorId}/buddy-notes")
    public List<com.meonjeobom.buddy.BuddyService.Relay> buddyNotes(@PathVariable long seniorId) { return buddy.relays(seniorId); }

    /** 홈 '오늘 상태 카드'. 앱 ParentStatus(seniorId, name, status, updatedAt) 모양 유지 */
    @GetMapping("/parents/{seniorId}/status")
    public Views.ParentStatusView status(@PathVariable long seniorId) { return care.parentStatus(seniorId); }

    /** 무응답 확인 화면: 진행 중인 확인 건 (없으면 204) */
    @GetMapping("/parents/{seniorId}/case")
    public ResponseEntity<Views.CaseView> openCase(@PathVariable long seniorId) {
        return care.openCaseOf(seniorId).map(ResponseEntity::ok).orElse(ResponseEntity.noContent().build());
    }

    /** 확인 기록 (AI 전화·가족·당번·규칙이 남긴 줄, 최신순) */
    @GetMapping("/parents/{seniorId}/log")
    public List<TimelineEntry> log(@PathVariable long seniorId) { return care.householdLog(seniorId); }

    /**
     * 무응답 확인 화면 버튼.
     * answer: TRYING(직접 걸어 볼게요) · REACHED(통화 완료) · NOT_REACHED(걸었지만 안 받으심) · CANT(지금 못 해요) · OUTING(외출·외박 중)
     */
    @PostMapping("/cases/{caseId}/answer")
    public Views.CaseView answer(@PathVariable long caseId, @RequestBody AnswerRequest req) {
        return care.familyAnswer(caseId, req.guardianId(), req.answer());
    }

    public record AnswerRequest(long guardianId, FamilyAnswer answer) {}

    /** 안부전화 시간 (설정 탭). 예: {"times": ["07:00", "21:00"]} */
    @GetMapping("/parents/{seniorId}/call-times")
    public Map<String, List<String>> callTimes(@PathVariable long seniorId) {
        return Map.of("times", care.callTimes(seniorId));
    }

    /** 정한 시각에 서버가 AI 안부전화를 건다. 빈 목록이면 끔. 하루 4번까지 */
    @PutMapping("/parents/{seniorId}/call-times")
    public Map<String, List<String>> setCallTimes(@PathVariable long seniorId, @RequestBody Map<String, List<String>> body) {
        return Map.of("times", care.setCallTimes(seniorId, body.get("times")));
    }

    /** 통화 기록 (최신순) */
    @GetMapping("/parents/{seniorId}/calls")
    public List<CallView> calls(@PathVariable Long seniorId) {
        List<CallView> calls = checkAgent.recent(seniorId);
        if (profiles.consent(seniorId).callSummary()) return calls;
        // '안부전화 내용 요약' 동의가 없으면 받았는지·언제였는지·위급 여부만 보낸다 (내용·요약·대화는 빼고)
        return calls.stream().map(c -> new CallView(c.callId(), c.startedAt(), c.status(), c.statusLabel(), c.durationSec(), List.of(),
                null, List.of(), null, c.emergency(), List.of(), List.of(), c.done(), c.script(), c.retry())).toList();
    }

    /** 시연용: 지금 AI 안부전화 걸기. 전화는 서버가 건다. */
    @PostMapping("/parents/{seniorId}/calls")
    public CallView callNow(@PathVariable Long seniorId) {
        return checkAgent.call(seniorId);
    }

    @ExceptionHandler(CheckAgent.TooSoon.class)
    public ResponseEntity<Map<String, String>> tooSoon(CheckAgent.TooSoon e) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of("message", e.getMessage(), "error", e.getMessage()));
    }

    @ExceptionHandler(CheckAgent.NotReady.class)
    public ResponseEntity<Map<String, String>> notReady(CheckAgent.NotReady e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("message", e.getMessage(), "error", e.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> callFailed(IllegalStateException e) {
        String m = "전화 서비스 오류: " + e.getMessage();
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("message", m, "error", m));
    }
}
