package com.meonjeobom.care;

import java.time.LocalDateTime;

/**
 * 지금 서울에 내려진 한파·폭염 특보. 기상청 특보 현황(실제)이나 대시보드의 시연 버튼에서 온다.
 *
 * @param level  "주의보" / "경보" (특보 없음이면 null)
 * @param tempC  중구 현재 기온 (기상청 초단기 실황, 모르면 null)
 * @param source "기상청" 또는 "시연"
 */
public record Weather(Kind kind, String level, Double tempC, String source, LocalDateTime at) {

    public enum Kind {
        NONE("특보 없음"), COLD("한파"), HEAT("폭염");

        public final String label;

        Kind(String label) { this.label = label; }
    }

    public static Weather none(Double tempC, String source) {
        return new Weather(Kind.NONE, null, tempC, source, LocalDateTime.now());
    }

    public boolean active() { return kind != Kind.NONE; }

    /** 예: "서울 한파경보", "특보 없음" */
    public String title() {
        return active() ? "서울 " + kind.label + (level == null ? "특보" : level) : kind.label;
    }
}
