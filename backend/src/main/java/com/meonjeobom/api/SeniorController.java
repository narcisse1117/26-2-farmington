package com.meonjeobom.api;

import com.meonjeobom.care.CareService;
import com.meonjeobom.care.Views;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 부모님 앱 홈 버튼 */
@RestController
@RequestMapping("/api/senior/{seniorId}")
@RequiredArgsConstructor
public class SeniorController {
    private final CareService care;

    /** '도와주세요' (앱에서 5초 취소 시간이 지난 뒤 호출) */
    @PostMapping("/sos")
    public Views.HouseholdView sos(@PathVariable long seniorId) { return care.parentSos(seniorId); }

    /** '저 괜찮아요' */
    @PostMapping("/ok")
    public Views.HouseholdView ok(@PathVariable long seniorId) { return care.parentOk(seniorId); }

    /** '오늘 외출해요' */
    @PostMapping("/outing")
    public Views.HouseholdView outing(@PathVariable long seniorId) { return care.parentOuting(seniorId); }
}
