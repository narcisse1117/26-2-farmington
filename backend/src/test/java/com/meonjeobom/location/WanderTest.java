package com.meonjeobom.location;

import com.meonjeobom.care.CareService;
import com.meonjeobom.incident.IncidentService;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.AgentKind;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 계획서 표 8 ④ 예방: 평소 동선 범위를 기록으로 계산하고 벗어나면 알린다 (규칙, 예측 AI 아님) */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class WanderTest {
    @Autowired LocationService location;
    @Autowired IncidentService incidents;
    @Autowired CareService care;

    @BeforeEach
    void clean() { incidents.reset(); care.reset(); location.seedDemo(); }

    @Test
    void 평소_범위_규칙() {
        UsualRange.Range few = UsualRange.of(List.of(0.1, 0.2), 1);
        assertThat(few.km()).isEqualTo(1.0);
        assertThat(few.basis()).startsWith("기록이 적어 기본 반경");
        UsualRange.Range r = UsualRange.of(Collections.nCopies(20, 0.4), 3);
        assertThat(r.km()).isEqualTo(0.5);
        assertThat(r.basis()).startsWith("최근 3일 위치 20개로 계산");
        assertThat(UsualRange.check(r, List.of(0.3, 0.4, 0.45), false).level()).isNull();         // 범위 안
        assertThat(UsualRange.check(r, List.of(0.6, 0.6, 0.6), false).level()).isNull();          // 낮에 범위 밖이지만 머묾
        assertThat(UsualRange.check(r, List.of(0.5, 0.7, 0.9), false).level()).isEqualTo("WATCH"); // 계속 멀어짐
        assertThat(UsualRange.check(r, List.of(0.6), true).level()).isEqualTo("HIGH");             // 밤에 범위 밖
        assertThat(UsualRange.check(r, List.of(1.6), false).level()).isEqualTo("HIGH");            // 범위의 3배 밖
    }

    @Test
    void 낮에_계속_멀어지면_가족에게_알리고_사고는_열지_않는다() {
        var checks = location.demoWander(false);
        assertThat(checks).anyMatch(c -> "WATCH".equals(c.level()));
        assertThat(incidents.all()).noneMatch(v -> v.seniorId() == 1);
        assertThat(care.householdLog(1)).anyMatch(t -> t.text().startsWith("위치: 평소 범위를 벗어나 계속 멀어지고 계세요") && t.text().endsWith("가족에게 알림"));
        assertThat(location.view(1, 101).usual().basis()).isNotBlank();
    }

    @Test
    void 밤에_범위를_벗어나면_예방_에이전트가_실종_대응을_연다() {
        var checks = location.demoWander(true);
        assertThat(checks).anyMatch(c -> "HIGH".equals(c.level()));
        IncidentView v = incidents.all().stream().filter(x -> x.seniorId() == 1).findFirst().orElseThrow();
        incidents.await(v.incidentId());
        v = incidents.view(v.incidentId());
        assertThat(v.type()).isEqualTo("MISSING");
        assertThat(v.openedBy()).isEqualTo("예방 에이전트 (위치)");
        var prevent = v.agents().stream().filter(a -> a.agent() == AgentKind.PREVENT).findFirst().orElseThrow();
        assertThat(prevent.findings()).anyMatch(f -> f.text().startsWith("감지 경로 · 위치 공유 · 밤에 평소 범위를 벗어나셨어요"))
                .anyMatch(f -> f.text().contains("예측 AI가 아님"));
        assertThat(v.first().items().get(0).name()).startsWith("마지막 위치");
        // 관제에는 좌표·거리 문장이 가지 않는다
        long id = v.incidentId();
        IncidentView ops = incidents.allForOps().stream().filter(o -> o.incidentId() == id).findFirst().orElseThrow();
        assertThat(ops.first().items()).noneMatch(i -> i.name().startsWith("마지막 위치"));
    }

    @Test
    void 시연_초기화를_하면_밤_이탈_시연을_다시_할_수_있다() {
        location.demoWander(true);
        IncidentView first = incidents.all().stream().filter(x -> x.seniorId() == 1).findFirst().orElseThrow();
        incidents.await(first.incidentId());
        incidents.reset();
        location.demoWander(true);
        IncidentView again = incidents.all().stream().filter(x -> x.seniorId() == 1).findFirst().orElseThrow();
        assertThat(again.type()).isEqualTo("MISSING");
        assertThat(again.openedBy()).isEqualTo("예방 에이전트 (위치)");
    }

    @Test
    void 관제에는_거리_자녀_위치_역할_메모가_가지_않는다() {
        location.demoWander(true);
        IncidentView v = incidents.all().stream().filter(x -> x.seniorId() == 1).findFirst().orElseThrow();
        incidents.await(v.incidentId());
        long id = v.incidentId();
        IncidentView ops = incidents.allForOps().stream().filter(o -> o.incidentId() == id).findFirst().orElseThrow();
        assertThat(ops.agents()).allSatisfy(a -> {
            assertThat(String.valueOf(a.headline())).doesNotContain("km (평소");
            assertThat(a.findings()).noneMatch(f -> f.text().contains("km (평소") || f.text().contains("평소 범위"));
        });
        assertThat(ops.family()).allSatisfy(g -> { assertThat(g.lat()).isNull(); assertThat(g.lng()).isNull(); });
        assertThat(ops.roles()).allSatisfy(r -> assertThat(r.note()).isNull());
        assertThat(care.householdLog(1)).noneMatch(t -> t.text().startsWith("위치:") && t.text().contains("km"));
    }
}
