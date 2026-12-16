package com.meonjeobom.api;

import com.meonjeobom.care.CareService;
import com.meonjeobom.care.Views;
import com.meonjeobom.incident.IncidentService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 부모님 앱 홈 버튼 */
@RestController
@RequestMapping("/api/senior/{seniorId}")
@RequiredArgsConstructor
public class SeniorController {
    private final CareService care;
    private final IncidentService incidents;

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
}
