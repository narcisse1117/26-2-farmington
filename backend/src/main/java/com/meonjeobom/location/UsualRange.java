package com.meonjeobom.location;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 평소 동선 범위와 이탈 감지 (계획서 표 8 ④ 예방 "평소 배회 동선 데이터 학습을 통한 이탈 징후").
 * 예측 AI가 아니라 규칙이다: 지난 기록에서 집으로부터의 거리 분포를 세어 '평소 범위'를 정하고, 새 위치가 그 밖에서
 * 계속 멀어지거나(낮) 밤에 범위를 벗어나면 알린다. 기록이 적으면 기본 반경을 쓰고 그렇다고 밝힌다.
 */
public final class UsualRange {
    /** km: 평소 범위 반경 · basis: 어떻게 정했는지 (화면에 그대로) */
    public record Range(double km, String basis, int days, int points) {}

    /** level: WATCH 살펴보기(가족에게 알림) · HIGH 실종 대응 먼저 · null 이상 없음 */
    public record Check(String level, double km, double usualKm, String reason) {}

    static final double MIN_KM = 0.5, DEFAULT_KM = 1.0, MARGIN = 1.3;
    static final int MIN_POINTS = 10;

    private UsualRange() {}

    /** 지난 기록(집에서 떨어진 거리들)으로 평소 범위. 상위 10%는 빼고(가끔 멀리 간 날) 여유 30%를 더한다 */
    public static Range of(List<Double> pastKm, int days) {
        if (pastKm.size() < MIN_POINTS)
            return new Range(DEFAULT_KM, "기록이 적어 기본 반경 " + DEFAULT_KM + "km (위치가 쌓이면 다시 계산)", days, pastKm.size());
        List<Double> s = new ArrayList<>(pastKm);
        Collections.sort(s);
        double p90 = s.get((int) Math.floor((s.size() - 1) * 0.9));
        double km = Math.max(MIN_KM, round(p90 * MARGIN));
        return new Range(km, "최근 " + days + "일 위치 " + s.size() + "개로 계산 (집에서 90%가 " + round(p90) + "km 안)", days, s.size());
    }

    /**
     * lastKm: 최근 위치들의 집까지 거리 (마지막이 지금). night: 밤 21시~6시.
     * 밤에 범위 밖 → HIGH · 낮에 범위의 3배 밖 → HIGH · 범위 밖에서 3번 연속 멀어짐(0.2km 이상) → WATCH
     */
    public static Check check(Range r, List<Double> lastKm, boolean night) {
        if (lastKm.isEmpty()) return new Check(null, 0, r.km(), null);
        double now = lastKm.get(lastKm.size() - 1);
        if (now <= r.km()) return new Check(null, now, r.km(), null);
        String where = "집에서 " + round(now) + "km (평소 " + r.km() + "km 안)";
        if (night) return new Check("HIGH", now, r.km(), "밤에 평소 범위를 벗어나셨어요 · " + where);
        if (now >= r.km() * 3) return new Check("HIGH", now, r.km(), "평소 범위보다 훨씬 멀리 가셨어요 · " + where);
        if (lastKm.size() >= 3) {
            double a = lastKm.get(lastKm.size() - 3), b = lastKm.get(lastKm.size() - 2);
            if (a < b && b < now && now - a >= 0.2) return new Check("WATCH", now, r.km(), "평소 범위를 벗어나 계속 멀어지고 계세요 · " + where);
        }
        return new Check(null, now, r.km(), null);
    }

    /** 두 점 사이 거리 (km) */
    public static double km(double lat1, double lng1, double lat2, double lng2) {
        double r = 6371, dLat = Math.toRadians(lat2 - lat1), dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2) + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * r * Math.asin(Math.sqrt(a));
    }

    static double round(double km) { return Math.round(km * 10) / 10.0; }
}
