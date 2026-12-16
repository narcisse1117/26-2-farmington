package com.meonjeobom.api;

import com.meonjeobom.buddy.BuddyService;
import com.meonjeobom.care.CareService;
import com.meonjeobom.care.Views;
import com.meonjeobom.incident.IncidentService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 부모님 앱 홈 버튼 */
@RestController
@RequestMapping("/api/senior/{seniorId}")
@RequiredArgsConstructor
public class SeniorController {
    private final CareService care;
    private final IncidentService incidents;
    private final BuddyService buddy;

    /** '도와주세요' (앱에서 5초 취소 시간이 지난 뒤 호출) */
    @PostMapping("/sos")
    public Views.HouseholdView sos(@PathVariable long seniorId) {
        Views.HouseholdView v = care.parentSos(seniorId);
        incidents.openFromSos(seniorId); // v2: 사고 건이 급성통증으로 열린다. 자녀가 종류를 바꿀 수 있다
        return v;
    }

    /** '저 괜찮아요' */
    @PostMapping("/ok")
    public Views.HouseholdView ok(@PathVariable long seniorId) { return care.parentOk(seniorId); }

    /** '오늘 외출해요' */
    @PostMapping("/outing")
    public Views.HouseholdView outing(@PathVariable long seniorId) { return care.parentOuting(seniorId); }

    // ---- 말벗 봄이 (P07) ----

    /** 대화창 열기. 처음이면 봄이가 최근 통화·대화로 먼저 말을 건다 */
    @GetMapping("/buddy")
    public BuddyService.BuddyView buddy(@PathVariable long seniorId) { return buddy.open(seniorId); }

    /** 부모님 말 {"text": "..."} */
    @PostMapping("/buddy")
    public BuddyService.BuddyView say(@PathVariable long seniorId, @RequestBody Map<String, String> body) {
        return buddy.say(seniorId, body.get("text"));
    }

    /** '응, 전해 줘' (text 없음) 또는 '자녀에게 전할 말' (text 있음) */
    @PostMapping("/buddy/relay")
    public BuddyService.BuddyView relay(@PathVariable long seniorId, @RequestBody(required = false) Map<String, String> body) {
        return buddy.relay(seniorId, body == null ? null : body.get("text"));
    }

    /** '괜찮아' */
    @PostMapping("/buddy/decline")
    public BuddyService.BuddyView decline(@PathVariable long seniorId) { return buddy.decline(seniorId); }
}
