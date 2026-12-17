package com.meonjeobom.api;

import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.CustomCare;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 심리고립 행정: 노인맞춤돌봄 신청 준비 → 누가 갈지 → 신청 → 방문 조사 → 선정 → 생활지원사 첫 방문. 가족만 */
@RestController
@RequestMapping("/api")
public class CustomCareController {
    private final CustomCare care;

    public CustomCareController(CustomCare care) { this.care = care; }

    @GetMapping("/guardian/incidents/{id}/custom-care")
    public CustomCare.View view(@PathVariable long id) { return care.view(id); }

    /** body: guardianId, assignee(선택 · 없으면 누른 사람) */
    @PostMapping("/guardian/incidents/{id}/custom-care/apply")
    public CustomCare.View apply(@PathVariable long id, @RequestBody Map<String, Object> body) {
        Long assignee = body.get("assignee") instanceof Number n ? n.longValue() : null;
        return care.apply(id, guardian(body), assignee);
    }

    /** body: guardianId · 맡은 사람이 주민센터에 신청했어요 */
    @PostMapping("/guardian/incidents/{id}/custom-care/applied")
    public CustomCare.View applied(@PathVariable long id, @RequestBody Map<String, Object> body) { return care.applied(id, guardian(body)); }

    /** 시연: 가장 최근 심리고립 사고를 한 단계 넘긴다 */
    @PostMapping("/ops/demo/custom-care-next")
    public CustomCare.View demoNext() { return care.demoNext(); }

    private static long guardian(Map<String, Object> body) {
        if (!(body.get("guardianId") instanceof Number n)) throw new CareException("guardianId 가 필요해요");
        return n.longValue();
    }
}
