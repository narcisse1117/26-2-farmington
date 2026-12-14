package com.meonjeobom.api;

import com.meonjeobom.event.SseHub;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

/** 관제 대시보드 */
@RestController
@RequestMapping("/api/ops")
@RequiredArgsConstructor
public class OpsController {
    private final SseHub sse;

    @GetMapping("/households")
    public List<Map<String, Object>> households() {
        // TODO: 관할 가구 목록
        return List.of();
    }

    /** 실시간 이벤트 (대시보드가 EventSource로 구독) */
    @GetMapping("/stream")
    public SseEmitter stream() {
        return sse.open();
    }
}
