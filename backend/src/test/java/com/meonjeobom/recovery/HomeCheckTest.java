package com.meonjeobom.recovery;

import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.DemoReplay;
import com.meonjeobom.incident.IncidentService;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.AgentKind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 계획서 표 8 ③ 예방: 집 점검표 → 코드 위험 점수 → 고칠 곳 · 복지용구 · 같은 구 낙상예방·주거개선 기관 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class HomeCheckTest {
    @Autowired HomeCheck home;
    @Autowired IncidentService incidents;
    @Autowired DemoReplay replay;

    @BeforeEach
    void clean() { home.reset(); incidents.reset(); }

    @Test
    void 점검표로_점수와_고칠_곳() {
        var r = home.get(1);
        assertThat(r.example()).isTrue();
        assertThat(r.score()).isEqualTo(10); // 사연(계단에서 넘어지심)에 맞춰 계단 난간도 '그래요'
        assertThat(r.level()).isEqualTo("위험");
        assertThat(r.fixes()).startsWith("욕실 · 변기·욕조 옆에 안전손잡이 달기").contains("욕실 · 욕실 바닥에 미끄럼 방지 매트 깔기", "현관·방 · 문턱 없애기 또는 경사판 놓기", "계단 · 계단 양쪽에 난간");
        assertThat(r.helpers()).anyMatch(h -> h.contains("복지용구"));
        r = home.save(1, Map.of("bath_bar", false, "bath_mat", false, "door_sill", false, "stair_rail", false));
        assertThat(r.example()).isFalse();
        assertThat(r.score()).isZero();
        assertThat(r.level()).isEqualTo("낮음");
        assertThatThrownBy(() -> home.save(1, Map.of("rm", true))).isInstanceOf(CareException.class);
    }

    @Test
    void 골절_퇴원_뒤_예방_줄에_집_점검_결과() {
        IncidentView v = replay.runNow("fracture");
        var prevent = v.agents().stream().filter(a -> a.agent() == AgentKind.PREVENT).findFirst().orElseThrow();
        assertThat(prevent.findings()).anyMatch(f -> f.text().equals("고칠 곳 · 욕실 · 변기·욕조 옆에 안전손잡이 달기") && f.source().label().contains("시연 예시 답"));
        assertThat(v.timeline()).anyMatch(t -> t.text().startsWith("넘어지기 쉬운 곳 4곳 · 위험 점수 10/16 (위험)"));
    }
}
