package com.meonjeobom.api;

import com.meonjeobom.incident.IsolationWatch;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 심리고립 예방: 안부 주의 (동네 위험도 + 생활 신호가 끊긴 시간). 사고를 열기 전에 가족에게 먼저 */
@RestController
@RequestMapping("/api")
public class WatchController {
    private final IsolationWatch watch;

    public WatchController(IsolationWatch watch) { this.watch = watch; }

    @GetMapping("/guardian/parents/{seniorId}/watch")
    public IsolationWatch.Check status(@PathVariable long seniorId) { return watch.status(seniorId); }

    /** 관제: 이름 없이 동 · 단계 · 이유 종류만 */
    @GetMapping("/ops/isolation-watch")
    public List<IsolationWatch.OpsRow> ops() { return watch.forOps(); }

    /** 시연: 시연 어머님의 생활 신호가 hours 시간 전에 끊긴 것처럼 → 바로 확인·알림 (기본 73시간 = 3일 기준을 막 넘김) */
    @PostMapping("/ops/demo/isolation-watch")
    public IsolationWatch.Check demo(@RequestBody(required = false) Map<String, Integer> body) {
        return watch.demoQuiet(body == null || body.get("hours") == null ? 73 : body.get("hours"));
    }
}
