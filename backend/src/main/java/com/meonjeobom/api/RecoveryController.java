package com.meonjeobom.api;

import com.meonjeobom.recovery.RecoveryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 회복 기록: 부모님 '오늘 할 일' ↔ 자녀 '회복' 탭의 회복 경과 리포트 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class RecoveryController {
    private final RecoveryService recovery;

    public record Mark(String kind, String value, Boolean done) {}

    @GetMapping("/senior/{seniorId}/today")
    public RecoveryService.Today today(@PathVariable long seniorId) { return recovery.today(seniorId); }

    @PostMapping("/senior/{seniorId}/today")
    public RecoveryService.Today mark(@PathVariable long seniorId, @RequestBody Mark m) {
        return recovery.record(seniorId, m.kind(), m.value(), m.done() == null || m.done());
    }

    @GetMapping("/guardian/parents/{seniorId}/recovery")
    public RecoveryService.Report report(@PathVariable long seniorId, @RequestParam(defaultValue = "7") int days) {
        return recovery.report(seniorId, days);
    }
}
