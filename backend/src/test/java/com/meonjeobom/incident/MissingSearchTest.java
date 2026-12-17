package com.meonjeobom.incident;

import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 안전실종 중재 (계획서 표 8 ④): 온가족 위치 공유 · 찾아본 곳 · 수색 현황 브리핑 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class MissingSearchTest {
    @Autowired IncidentService incidents;
    @Autowired MissingKit kit;
    @Autowired MissingSearch search;

    @BeforeEach
    void clean() { incidents.reset(); kit.reset(); search.reset(); }

    long open() {
        long id = incidents.open(1, 101, IncidentType.MISSING, "집에 안 계세요", null).incidentId();
        incidents.await(id);
        return id;
    }

    @Test
    void 찾아볼_곳은_집_주변과_자주_가시던_곳이고_현장에서_누르면_현장_확인() {
        long id = open();
        MissingSearch.View v = search.view(id, 101);
        assertThat(v.active()).isTrue();
        assertThat(v.places()).extracting(MissingSearch.Place::name).containsExactly("집 주변", "중앙시장", "남산공원 산책로", "동네 경로당");
        MissingSearch.Place market = v.places().get(1);
        // 시장 바로 옆에서 공유를 켜고 누르면 현장 확인
        search.report(id, 101, market.lat() + 0.0005, market.lng(), true);
        MissingSearch.View after = search.check(id, 101, "중앙시장");
        assertThat(after.places().get(1).checked()).isTrue();
        assertThat(after.places().get(1).onSite()).isTrue();
        assertThat(after.brief()).startsWith("수색 현황").contains("중앙시장 봤어요 (현장)").contains("아직 안 본 곳: 집 주변, 남산공원 산책로, 동네 경로당")
                .contains("에게 권해요");
        // 위치 없이 누르면 현장 확인은 없다
        MissingSearch.View far = search.check(id, 102, "동네 경로당");
        assertThat(far.places().get(3).onSite()).isFalse();
    }

    @Test
    void 관제에는_수색_위치와_브리핑_내용이_가지_않고_횟수만_간다() {
        long id = open();
        search.report(id, 101, 37.56, 126.99, true);
        search.check(id, 101, "중앙시장");
        IncidentView ops = incidents.allForOps().stream().filter(v -> v.incidentId() == id).findFirst().orElseThrow();
        assertThat(ops.timeline()).noneMatch(t -> t.text().startsWith("수색 현황") || t.text().contains("중앙시장"));
        assertThat(ops.timeline()).anyMatch(t -> t.text().startsWith("수색 브리핑 ") && t.text().contains("찾아본 곳 1/4"));
        // 가족 화면에는 브리핑 원문
        assertThat(incidents.view(id).timeline()).anyMatch(t -> t.text().startsWith("수색 현황") && t.text().contains("중앙시장 봤어요"));
    }

    @Test
    void 찾으면_가족_위치를_지우고_더_받지_않는다() {
        long id = open();
        search.report(id, 101, 37.56, 126.99, true);
        assertThat(search.view(id, 102).members()).anyMatch(m -> m.id() == 101 && m.sharing() && m.lat() != null);
        incidents.found(id, 101, false);
        incidents.await(id);
        MissingSearch.View v = search.view(id, 102);
        assertThat(v.active()).isFalse();
        assertThat(v.members()).allMatch(m -> !m.sharing() && m.lat() == null);
        assertThatThrownBy(() -> search.report(id, 101, 37.56, 126.99, true)).isInstanceOf(CareException.class);
    }

    @Test
    void 시연_버튼은_공유를_켜고_한_번에_한_곳씩_찾아본다() {
        long id = open();
        assertThat(search.demoMove()).containsEntry("step", "공유 시작");
        assertThat(search.view(id, 101).members()).allMatch(MissingSearch.Member::sharing);
        search.demoMove();
        MissingSearch.View v = search.view(id, 101);
        assertThat(v.places().stream().filter(MissingSearch.Place::checked).count()).isEqualTo(1);
        assertThat(v.places().stream().filter(MissingSearch.Place::checked).findFirst().orElseThrow().onSite()).isTrue();
        assertThat(v.briefs()).isEqualTo(2);
    }

    @Test
    void 다른_가구_자녀는_볼_수_없다() {
        long id = open();
        assertThatThrownBy(() -> search.view(id, 999)).isInstanceOf(CareException.class);
    }
}
