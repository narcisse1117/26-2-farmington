package com.meonjeobom.event;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/** 대시보드로 실시간 이벤트를 보내는 곳. 서버 1대 기준 */
@Component
public class SseHub {
    private final Set<SseEmitter> emitters = new CopyOnWriteArraySet<>();

    public SseEmitter open() {
        SseEmitter em = new SseEmitter(0L);
        emitters.add(em);
        em.onCompletion(() -> emitters.remove(em));
        em.onTimeout(() -> emitters.remove(em));
        em.onError(e -> emitters.remove(em));
        send(em, "hello", Map.of("ok", true));
        return em;
    }

    public void broadcast(String name, Object data) {
        emitters.forEach(em -> send(em, name, data));
    }

    /** 연결이 끊겼는지 알 수 있게 15초마다 신호 */
    @Scheduled(fixedRate = 15_000)
    void ping() { broadcast("ping", Map.of("t", System.currentTimeMillis())); }

    private void send(SseEmitter em, String name, Object data) {
        try {
            em.send(SseEmitter.event().name(name).data(data));
        } catch (IOException | IllegalStateException e) {
            emitters.remove(em);
        }
    }
}
