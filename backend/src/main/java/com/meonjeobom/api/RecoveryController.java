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
    private final com.meonjeobom.recovery.BrainTraining brain;

    /** 두뇌 체조 (부모님): 오늘 3문제 · 답하기. 채점은 코드 */
    @GetMapping("/senior/{seniorId}/brain")
    public com.meonjeobom.recovery.BrainTraining.Today brainToday(@PathVariable long seniorId) { return brain.today(seniorId); }

    public record BrainAnswer(String questionId, String choice) {}

    @PostMapping("/senior/{seniorId}/brain")
    public com.meonjeobom.recovery.BrainTraining.Answer brainAnswer(@PathVariable long seniorId, @RequestBody BrainAnswer b) {
        return brain.answer(seniorId, b.questionId(), b.choice());
    }

    private final com.meonjeobom.recovery.HomeCheck homeCheck;

    /** 집 낙상 위험 점검 (자녀): 점검표 · 위험 점수 · 고칠 방법 · 도와주는 곳 (코드 계산) */
    @GetMapping("/guardian/parents/{seniorId}/home-check")
    public com.meonjeobom.recovery.HomeCheck.Result homeCheck(@PathVariable long seniorId) { return homeCheck.get(seniorId); }

    @PutMapping("/guardian/parents/{seniorId}/home-check")
    public com.meonjeobom.recovery.HomeCheck.Result saveHomeCheck(@PathVariable long seniorId, @RequestBody java.util.Map<String, Boolean> answers) {
        return homeCheck.save(seniorId, answers);
    }

    /** 두뇌 체조 (자녀): 최근 점수와 추세 (진단 아님) */
    @GetMapping("/guardian/parents/{seniorId}/brain")
    public com.meonjeobom.recovery.BrainTraining.Report brainReport(@PathVariable long seniorId, @RequestParam(defaultValue = "7") int days) {
        return brain.report(seniorId, Math.max(1, Math.min(days, 30)));
    }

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
