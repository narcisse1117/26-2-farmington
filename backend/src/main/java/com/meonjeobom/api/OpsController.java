package com.meonjeobom.api;

import com.meonjeobom.agent.WeatherWatch;
import com.meonjeobom.care.CareService;
import com.meonjeobom.care.CareException;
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
    private final WeatherWatch weather;
    private final com.meonjeobom.buddy.BuddyService buddy;
    private final com.meonjeobom.buddy.ParentMemory memory;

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

    /**
     * 시연: 가구에 모의 위기정보(단전·체납 등)를 넣는다. 실제 위기가구 정보(한국사회보장정보원)는 개인 단위라 지자체 권한으로만 연계되므로
     * 화면에 늘 "(모의)"가 붙는다. 본문이 없거나 signals 가 비면 지운다
     */
    @PostMapping("/demo/crisis/{id}")
    public Views.HouseholdView demoCrisis(@PathVariable long id, @RequestBody(required = false) Map<String, List<String>> body) {
        return care.demoCrisis(id, body == null ? List.of() : body.getOrDefault("signals", List.of()));
    }

    private final com.meonjeobom.location.LocationService location;
    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.incident.LifeSignals signals;

    /** 시연: 시연 가구 어머님이 평소 범위 밖으로 걸어 나가는 위치를 넣는다 ("예시" 동선). night=true 면 밤으로 친다 */
    @PostMapping("/demo/wander")
    public List<com.meonjeobom.location.UsualRange.Check> demoWander(@RequestParam(defaultValue = "false") boolean night) {
        return location.demoWander(night);
    }

    /** 지금 특보 (기상청 또는 시연) */
    @GetMapping("/weather")
    public Views.WeatherView weather() { return care.snapshot().weather(); }

    /**
     * 시연 제어: 특보를 덮어쓴다. kind = COLD(한파) · HEAT(폭염) · NONE(특보 없음) · LIVE(기상청 실제 값으로)
     * 특보가 뜨면 해당 날씨 취약 가구가 오늘 집중 확인 대상이 된다.
     */
    @PostMapping("/weather")
    public Views.WeatherView setWeather(@RequestBody Map<String, String> body) {
        try {
            weather.set(body.get("kind"));
        } catch (IllegalArgumentException e) {
            throw new CareException(e.getMessage());
        }
        return care.snapshot().weather();
    }

    /** 시연을 처음 상태로 */
    @PostMapping("/reset")
    public Map<String, Object> reset() {
        care.reset();
        location.seedDemo();                 // 시연 동선·평소 범위·이탈 알림 시각도 처음으로
        if (signals != null) signals.reset(); // 생존 신호도 비운다 (안 그러면 무응답 시연이 막힘)
        buddy.reset();
        memory.reset();
        return Map.of("reset", true);
    }

    /** 실시간 이벤트 (EventSource). 'change'가 오면 snapshot 을 다시 읽는다 */
    @GetMapping("/stream")
    public SseEmitter stream() { return sse.open(); }
}
