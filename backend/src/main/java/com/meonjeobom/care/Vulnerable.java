package com.meonjeobom.care;

/** 날씨 취약. 가입 문진 결과에서 정해진다 (지금은 시연 가구에 미리 넣어 둠) */
public enum Vulnerable {
    COLD("한랭 취약", Weather.Kind.COLD),
    HEAT("폭염 취약", Weather.Kind.HEAT);

    public final String label;
    public final Weather.Kind weather;

    Vulnerable(String label, Weather.Kind weather) {
        this.label = label;
        this.weather = weather;
    }
}
