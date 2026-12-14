package com.meonjeobom.api;

import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 부모 앱 */
@RestController
@RequestMapping("/api/senior")
public class SeniorController {

    /** 신고 버튼 */
    @PostMapping("/{seniorId}/sos")
    public Map<String, Object> sos(@PathVariable Long seniorId) {
        // TODO: 신고 이벤트 기록 → 자녀·관제에 알림
        return Map.of("seniorId", seniorId, "received", true);
    }
}
