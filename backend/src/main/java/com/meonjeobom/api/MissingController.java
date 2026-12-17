package com.meonjeobom.api;

import com.meonjeobom.incident.MissingKit;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 안전실종 행정: 112 신고 정보 한 장 · 실종경보 발령 확인 · 지문 사전등록 여부 (가족만, 관제 시연 버튼 하나) */
@RestController
@RequestMapping("/api")
public class MissingController {
    private final MissingKit kit;

    public MissingController(MissingKit kit) { this.kit = kit; }

    /** 신고 정보 한 장 (가족만) */
    @GetMapping("/guardian/incidents/{id}/missing-sheet")
    public MissingKit.Sheet sheet(@PathVariable long id, @RequestParam long guardianId) { return kit.sheet(id, guardianId); }

    /** 칸 채우기: {guardianId, clothes?, height?, features?, places?, fingerprint?} · 보낸 칸만 바뀐다 */
    @PostMapping("/guardian/incidents/{id}/missing-sheet")
    public MissingKit.Sheet save(@PathVariable long id, @RequestBody Map<String, Object> body) {
        Object g = body.get("guardianId");
        if (!(g instanceof Number n)) throw new com.meonjeobom.care.CareException("guardianId 가 필요해요");
        return kit.save(id, n.longValue(), body);
    }

    /** 관제 시연: 경찰이 실종경보를 낸 것처럼 (찾는 중인 실종 사고에). 실제 경보는 읽지 않는다 */
    @PostMapping("/ops/demo/amber")
    public Map<String, Integer> amber() { return Map.of("sent", kit.demoIssue()); }
}
