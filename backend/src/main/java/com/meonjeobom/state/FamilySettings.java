package com.meonjeobom.state;

import com.fasterxml.jackson.core.type.TypeReference;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 가족이 자녀 앱 설정에서 바꾼 값 (부모님마다). 바꾼 적 없으면 비어 있고, 읽는 쪽이 기본값을 쓴다.
 * retryMinutes: 안부전화를 안 받으시면 몇 분 뒤 한 번 더 (0 = 안 함)
 * contactOrder: 긴급 연락을 받는 자녀 순서 · handoffMinutes: 앞사람이 응답 없으면 몇 분 뒤 다음 사람에게
 */
@Component
public class FamilySettings {
    public record Settings(Integer retryMinutes, List<Long> contactOrder, Integer handoffMinutes) {}

    private final Map<Long, Settings> bySenior = new ConcurrentHashMap<>();
    @Autowired(required = false) private StateStore store;

    public Optional<Settings> of(long seniorId) { return Optional.ofNullable(bySenior.get(seniorId)); }

    public Settings save(long seniorId, Settings s) {
        bySenior.put(seniorId, s);
        if (store != null) store.mark("settings", () -> Map.copyOf(bySenior));
        return s;
    }

    public void forget(long seniorId) {
        if (bySenior.remove(seniorId) != null && store != null) store.mark("settings", () -> Map.copyOf(bySenior));
    }

    /** 안부전화를 안 받으시면 다시 걸 분. 가족이 정한 값이 없으면 null */
    public Integer retryMinutes(long seniorId) { return of(seniorId).map(Settings::retryMinutes).orElse(null); }

    @EventListener(ApplicationReadyEvent.class)
    public void restore() {
        if (store == null) return;
        store.load("settings").ifPresent(n -> bySenior.putAll(store.json().convertValue(n, new TypeReference<Map<Long, Settings>>() {})));
    }
}
