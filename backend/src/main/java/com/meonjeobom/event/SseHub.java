package com.meonjeobom.event;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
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
        return em;
    }

    public void broadcast(String name, Object data) {
        for (SseEmitter em : emitters) {
            try {
                em.send(SseEmitter.event().name(name).data(data));
            } catch (IOException e) {
                emitters.remove(em);
            }
        }
    }
}
