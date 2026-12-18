package com.meonjeobom.incident;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 부모님이 살아 계시다는 다른 신호 (예방 에이전트가 읽는다): 부모님 앱 '괜찮아요'·'외출해요', 위치 공유 갱신, 말벗 봄이 대화, 받은 안부전화.
 * 안부전화를 한 번 못 받으셨다고 바로 심리고립 대응을 열지 않도록, 먼저 이 신호들을 본다 (계획서 사례 ⑤: 알고 보니 휴대폰 고장).
 * 무엇이 언제 왔는지만 남긴다 (내용·위치 좌표는 남기지 않는다).
 */
@Component
public class LifeSignals {
    public record Seen(String what, LocalDateTime at) {}

    private final Map<Long, Map<String, LocalDateTime>> last = new ConcurrentHashMap<>();

    public void saw(long seniorId, String what) { saw(seniorId, what, LocalDateTime.now()); }

    /** 시연: 이 시각까지 새 신호를 받지 않는다 (시연폰·에뮬레이터 위치가 계속 들어와 '신호 끊김' 시연이 바로 풀리지 않게) */
    private final Map<Long, LocalDateTime> hush = new ConcurrentHashMap<>();
    public void hush(long seniorId, java.time.Duration d) { hush.put(seniorId, LocalDateTime.now().plus(d)); }

    public void saw(long seniorId, String what, LocalDateTime at) {
        LocalDateTime h = hush.get(seniorId);
        if (h != null && LocalDateTime.now().isBefore(h) && !at.isBefore(LocalDateTime.now().minusMinutes(1))) return;
        last.computeIfAbsent(seniorId, k -> new ConcurrentHashMap<>()).merge(what, at, (a, b) -> a.isAfter(b) ? a : b);
    }

    /** within 안에 들어온 신호, 최근 것부터 */
    public List<Seen> recent(long seniorId, Duration within) {
        LocalDateTime from = LocalDateTime.now().minus(within);
        return last.getOrDefault(seniorId, Map.of()).entrySet().stream()
                .filter(e -> !e.getValue().isBefore(from))
                .map(e -> new Seen(e.getKey(), e.getValue()))
                .sorted(Comparator.comparing(Seen::at).reversed()).toList();
    }

    /** "위치 공유 25분 전 · 말벗 봄이 대화 2시간 전" */
    public static String describe(List<Seen> seen) {
        LocalDateTime now = LocalDateTime.now();
        return String.join(" · ", seen.stream().map(s -> s.what() + " " + ago(Duration.between(s.at(), now))).toList());
    }

    static String ago(Duration d) {
        long m = Math.max(0, d.toMinutes());
        return m < 1 ? "방금" : m < 60 ? m + "분 전" : (m / 60) + "시간 전";
    }

    /** 위기정보 (가구별, 지금은 시연용 모의 값). 돌봄 쪽이 알려 준다 */
    private volatile java.util.function.Function<Long, List<String>> crisis = id -> List.of();
    public void crisisFrom(java.util.function.Function<Long, List<String>> f) { this.crisis = f; }
    public List<String> crisis(long seniorId) { try { return crisis.apply(seniorId); } catch (RuntimeException e) { return List.of(); } }

    public void reset() { last.clear(); hush.clear(); }

    public void forget(long seniorId) { last.remove(seniorId); }
}
