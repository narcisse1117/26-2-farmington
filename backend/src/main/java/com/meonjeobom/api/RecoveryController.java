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
    private final com.meonjeobom.medication.Medications medications;
    private final com.meonjeobom.incident.data.Profiles profiles;

    public record MedView(java.util.Map<String, java.util.List<String>> schedule, com.meonjeobom.medication.Medications.Check check) {}

    /** 자녀: 복약표 + 식약처 DUR 대조 (어머님 화면에는 주의 문구를 띄우지 않는다) */
    @GetMapping("/guardian/parents/{seniorId}/medications")
    public MedView medications(@PathVariable long seniorId) {
        var meds = profiles.health(seniorId).medicines(); // 동의 없으면 400
        return new MedView(com.meonjeobom.medication.Medications.schedule(meds), medications.check(meds));
    }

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
