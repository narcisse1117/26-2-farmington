package com.meonjeobom.api;

import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.MissingSearch;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 안전실종 수색 현황판 (중재 에이전트): 온가족 위치 공유 · 찾아본 곳 · 수색 현황 브리핑. 가족만 */
@RestController
@RequestMapping("/api")
public class SearchController {
    private final MissingSearch search;

    public SearchController(MissingSearch search) { this.search = search; }

    @GetMapping("/guardian/incidents/{id}/search")
    public MissingSearch.View view(@PathVariable long id, @RequestParam long guardianId) { return search.view(id, guardianId); }

    /** body: guardianId, sharing(true/false), lat, lng */
    @PostMapping("/guardian/incidents/{id}/search/me")
    public MissingSearch.View me(@PathVariable long id, @RequestBody Map<String, Object> body) {
        return search.report(id, guardian(body), num(body.get("lat")), num(body.get("lng")), !Boolean.FALSE.equals(body.get("sharing")));
    }

    /** body: guardianId, place */
    @PostMapping("/guardian/incidents/{id}/search/check")
    public MissingSearch.View check(@PathVariable long id, @RequestBody Map<String, Object> body) {
        Object p = body.get("place");
        if (p == null) throw new CareException("찾아본 곳을 골라 주세요");
        return search.check(id, guardian(body), p.toString());
    }

    /** 시연: 형제 위치를 움직인다 (누를 때마다 한 단계) */
    @PostMapping("/ops/demo/search-move")
    public Map<String, Object> demoMove() { return search.demoMove(); }

    private static long guardian(Map<String, Object> body) {
        if (!(body.get("guardianId") instanceof Number n)) throw new CareException("guardianId 가 필요해요");
        return n.longValue();
    }

    private static Double num(Object o) { return o instanceof Number n ? n.doubleValue() : null; }
}
