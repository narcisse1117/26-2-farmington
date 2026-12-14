package com.meonjeobom.api;

import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 자녀 앱 */
@RestController
@RequestMapping("/api/guardian")
public class GuardianController {

    /** 부모 상태 */
    @GetMapping("/parents/{seniorId}/status")
    public Map<String, Object> status(@PathVariable Long seniorId) {
        // TODO: 기획 확정 후 실제 상태 항목으로 교체
        return Map.of("seniorId", seniorId, "name", "어머니", "status", "확인 전", "updatedAt", java.time.LocalDateTime.now().toString());
    }
}
