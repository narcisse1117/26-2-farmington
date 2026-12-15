package com.meonjeobom.api;

import com.meonjeobom.care.CareService;
import com.meonjeobom.care.TimelineEntry;
import com.meonjeobom.care.Views;
import com.meonjeobom.event.SseHub;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

/** 관제 대시보드 (지역센터·구청) */
@RestController
@RequestMapping("/api/ops")
@RequiredArgsConstructor
public class OpsController {
    private final SseHub sse;
    private final CareService care;

    /** 화면 전체를 한 번에: 요약, 가구, 진행 중·끝난 확인 건, 최근 기록 */
    @GetMapping("/snapshot")
    public Views.Snapshot snapshot() { return care.snapshot(); }

    @GetMapping("/households")
    public List<Views.HouseholdView> households() { return care.snapshot().households(); }

    @GetMapping("/households/{id}/log")
    public List<TimelineEntry> log(@PathVariable long id) { return care.householdLog(id); }

    @GetMapping("/cases/{caseId}")
    public Views.CaseView caseView(@PathVariable long caseId) { return care.caseView(caseId); }

    /** 관제가 확인 건을 직접 마감 (119 처리 끝, 전화로 확인 등) */
    @PostMapping("/cases/{caseId}/close")
    public Views.CaseView close(@PathVariable long caseId, @RequestBody(required = false) Map<String, String> body) {
        return care.opsClose(caseId, body == null ? null : body.get("note"));
    }

    /** 시연을 처음 상태로 */
    @PostMapping("/reset")
    public Map<String, Object> reset() {
        care.reset();
        return Map.of("reset", true);
    }

    /** 실시간 이벤트 (EventSource). 'change'가 오면 snapshot 을 다시 읽는다 */
    @GetMapping("/stream")
    public SseEmitter stream() { return sse.open(); }
}
