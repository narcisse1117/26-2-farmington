package com.meonjeobom.agent;

import com.meonjeobom.care.CareService;
import com.meonjeobom.care.Weather;
import com.meonjeobom.external.KmaWeather;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 분석 에이전트의 날씨 부분: 10분마다 기상청 특보를 보고 바뀌면 {@link CareService#weatherChanged}로 알린다.
 * 해커톤 당일 실제 특보가 없을 수 있어 대시보드의 시연 버튼으로 특보를 덮어쓸 수 있다 (LIVE로 되돌림).
 */
@Component
public class WeatherWatch {

    private static final Logger log = LoggerFactory.getLogger(WeatherWatch.class);

    private final KmaWeather kma;
    private final CareService care;
    /** 시연으로 덮어쓴 특보. null이면 기상청 실제 값 */
    private volatile Weather demo;
    private volatile Double lastTemp;

    public WeatherWatch(KmaWeather kma, CareService care) {
        this.kma = kma;
        this.care = care;
    }

    @Scheduled(initialDelay = 3_000, fixedDelay = 600_000)
    void poll() {
        if (demo != null || !kma.ready()) return;
        try {
            Weather w = kma.now();
            lastTemp = w.tempC();
            care.weatherChanged(w);
        } catch (RuntimeException e) {
            log.warn("기상청 특보 확인 실패 (다음에 다시): {}", e.getMessage());
        }
    }

    /** kind: COLD · HEAT · NONE (시연으로 덮어씀), LIVE (기상청 실제 값으로 되돌림) */
    public Weather set(String kind) {
        if ("LIVE".equalsIgnoreCase(kind)) {
            demo = null;
            care.weatherChanged(Weather.none(lastTemp, "기상청")); // 실제 값이 오기 전 잠깐 '특보 없음'
            poll();
            return care.weather();
        }
        Weather.Kind k;
        try {
            k = Weather.Kind.valueOf(kind.toUpperCase());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new IllegalArgumentException("kind는 COLD, HEAT, NONE, LIVE 중 하나");
        }
        // 시연 기온은 그럴듯한 값 (실제 기온과 섞이면 헷갈리므로)
        Double temp = switch (k) { case COLD -> -12.0; case HEAT -> 35.0; case NONE -> lastTemp; };
        demo = new Weather(k, k == Weather.Kind.NONE ? null : "경보", temp, "시연", java.time.LocalDateTime.now());
        care.weatherChanged(demo);
        return demo;
    }
}
