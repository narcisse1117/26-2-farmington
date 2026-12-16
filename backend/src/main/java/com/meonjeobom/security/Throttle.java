package com.meonjeobom.security;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 같은 대상(주소·번호)이 정한 시간 안에 정한 횟수만큼 실패하면 그 시간 동안 막는다 */
public class Throttle {
    private final int max;
    private final long windowSec;
    private final Map<String, long[]> hits = new ConcurrentHashMap<>(); // key → {횟수, 첫 실패 시각(초)}

    public Throttle(int max, long windowSec) { this.max = max; this.windowSec = windowSec; }

    static long now() { return System.currentTimeMillis() / 1000; }

    public boolean blocked(String key) {
        long[] h = hits.get(key);
        if (h == null) return false;
        if (now() - h[1] >= windowSec) { hits.remove(key); return false; }
        return h[0] >= max;
    }

    /** 실패(또는 사용) 한 번 기록. 기록 뒤 막혔으면 true */
    public boolean fail(String key) {
        long t = now();
        long[] h = hits.compute(key, (k, v) -> v == null || t - v[1] >= windowSec ? new long[]{1, t} : new long[]{v[0] + 1, v[1]});
        if (hits.size() > 10_000) hits.entrySet().removeIf(e -> t - e.getValue()[1] >= windowSec);
        return h[0] >= max;
    }

    public void clear(String key) { hits.remove(key); }
}
