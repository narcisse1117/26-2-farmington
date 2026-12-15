package com.meonjeobom.api;

import com.meonjeobom.agent.CheckAgent;
import com.meonjeobom.agent.CheckAgent.CallView;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 자녀 앱 */
@RestController
@RequestMapping("/api/guardian")
public class GuardianController {

    private final CheckAgent checkAgent;

    public GuardianController(CheckAgent checkAgent) {
        this.checkAgent = checkAgent;
    }

    /** 부모 상태 */
    @GetMapping("/parents/{seniorId}/status")
    public Map<String, Object> status(@PathVariable Long seniorId) {
        // TODO: 기획 확정 후 실제 상태 항목으로 교체
        return Map.of("seniorId", seniorId, "name", "어머니", "status", "확인 전", "updatedAt", java.time.LocalDateTime.now().toString());
    }

    /** 통화 기록 (최신순) */
    @GetMapping("/parents/{seniorId}/calls")
    public List<CallView> calls(@PathVariable Long seniorId) {
        return checkAgent.recent(seniorId);
    }

    /** 시연용: 지금 AI 안부전화 걸기. 전화는 서버가 건다. */
    @PostMapping("/parents/{seniorId}/calls")
    public CallView callNow(@PathVariable Long seniorId) {
        return checkAgent.call(seniorId);
    }

    @ExceptionHandler(CheckAgent.TooSoon.class)
    public ResponseEntity<Map<String, String>> tooSoon(CheckAgent.TooSoon e) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of("message", e.getMessage()));
    }

    @ExceptionHandler(CheckAgent.NotReady.class)
    public ResponseEntity<Map<String, String>> notReady(CheckAgent.NotReady e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("message", e.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> callFailed(IllegalStateException e) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("message", "전화 서비스 오류: " + e.getMessage()));
    }
}
