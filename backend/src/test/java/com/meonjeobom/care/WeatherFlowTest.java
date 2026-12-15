package com.meonjeobom.care;

import com.meonjeobom.event.SseHub;
import com.meonjeobom.external.KmaWeather;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** 한파 밤 시나리오: 특보 → 취약 가구 집중 확인 → 무응답 두 번 → '위험' */
class WeatherFlowTest {
    CareService care;

    static Weather cold() { return new Weather(Weather.Kind.COLD, "경보", -12.0, "시연", LocalDateTime.now()); }

    @BeforeEach
    void setUp() { care = new CareService(new SseHub()); }

    @Test
    void 한파특보면_한랭취약_가구만_집중확인() {
        care.weatherChanged(cold());
        var s = care.snapshot();
        assertThat(s.weather().title()).isEqualTo("서울 한파경보");
        assertThat(s.households()).filteredOn(Views.HouseholdView::focus).extracting(Views.HouseholdView::id).containsExactly(1L, 3L);
        assertThat(care.householdLog(1)).anyMatch(e -> e.actor().equals("분석") && e.text().contains("난방비 부담"));
        assertThat(care.focus(4)).isFalse(); // 4번은 폭염 취약만
    }

    @Test
    void 특보날_두번_안받으면_위험_특보없으면_주의() {
        care.weatherChanged(cold());
        care.callResult(1, false, null, null, null);
        assertThat(care.household(1).risk().label()).isEqualTo("주의"); // 2 + 2 + 1
        care.callResult(1, false, null, null, null);
        var r = care.household(1).risk();
        assertThat(r.score()).isEqualTo(8);
        assertThat(r.label()).isEqualTo("위험");
        assertThat(care.householdLog(1)).anyMatch(e -> e.actor().equals("판단") && e.text().startsWith("위험 8점"));
        assertThat(care.snapshot().summary().danger()).isEqualTo(1);

        // 같은 상황이라도 특보가 없으면 주의
        CareService plain = new CareService(new SseHub());
        plain.callResult(1, false, null, null, null);
        plain.callResult(1, false, null, null, null);
        assertThat(plain.household(1).risk().label()).isEqualTo("주의");
    }

    @Test
    void 위험_가구가_확인건_맨위() {
        care.weatherChanged(cold());
        care.callResult(1, false, null, null, null);
        care.callResult(2, false, null, null, null); // 2번은 한랭 취약 아님 → 나중에 열려도 아래
        care.callResult(1, false, null, null, null);
        assertThat(care.snapshot().openCases().get(0).householdId()).isEqualTo(1L);
    }

    @Test
    void 받으면_점수가_내려감() {
        care.weatherChanged(cold());
        care.callResult(1, false, null, null, null);
        care.callResult(1, false, null, null, null);
        care.callResult(1, true, "보일러 켜 놨어", "난방 켜 두심", java.util.List.of());
        assertThat(care.household(1).risk().label()).isEqualTo("낮음"); // 특보 +2만
    }

    @Test
    void 특보_글에서_서울_한파폭염만() {
        assertThat(KmaWeather.parse("o 풍랑주의보 : 동해전해상\no 한파주의보 : 강원도(철원)\n").kind()).isEqualTo(Weather.Kind.NONE);
        var a = KmaWeather.parse("o 한파주의보 : 경기도(가평), 서울(동북권, 서북권)\no 한파경보 : 서울(서남권)\n");
        assertThat(a.kind()).isEqualTo(Weather.Kind.COLD);
        assertThat(a.level()).isEqualTo("경보");
        assertThat(KmaWeather.parse("o 폭염경보 : 서울(동남권), 인천\n").kind()).isEqualTo(Weather.Kind.HEAT);
    }
}
