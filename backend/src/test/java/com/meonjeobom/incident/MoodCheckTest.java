package com.meonjeobom.incident;

import com.meonjeobom.buddy.BuddyService;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.data.Profiles;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import static org.assertj.core.api.Assertions.assertThat;

/** 안전실종 치료·회복 (계획서 표 8 ④): 지역사회 상담 연계 + 찾은 뒤 2주 말벗 마음 체크 (그날 일은 묻지 않음) */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class MoodCheckTest {
    @Autowired IncidentService incidents;
    @Autowired MoodCheck mood;
    @Autowired BuddyService buddy;
    @Autowired Profiles profiles;

    @BeforeEach
    void clean() { incidents.reset(); mood.reset(); buddy.reset(); }

    @AfterEach
    void consentBack() { profiles.saveConsent(1, null, null, false); }

    long foundIncident() {
        long id = incidents.open(1, 101, IncidentType.MISSING, "집에 안 계세요", null).incidentId();
        incidents.await(id);
        incidents.found(id, 101, false);
        incidents.await(id);
        return id;
    }

    @Test
    void 찾은_뒤_치료회복이_구_정신건강복지센터를_잇고_마음_체크를_켠다() {
        long id = foundIncident();
        AgentLane care = incidents.view(id).agents().stream().filter(a -> a.agent() == AgentKind.CARE).findFirst().orElseThrow();
        assertThat(care.findings()).anyMatch(f -> f.text().startsWith("지역사회 상담 · 중구 정신건강복지센터"))
                .anyMatch(f -> f.text().contains("심리상담 바우처") && f.text().contains("129"))
                .anyMatch(f -> f.text().startsWith("마음 체크 · 2주"));
        assertThat(mood.status(1).active()).isTrue();
    }

    @Test
    void 봄이는_평소_안부만_묻고_그날_일은_묻지_않는다() {
        foundIncident();
        var v = buddy.open(1);
        String asked = v.messages().get(v.messages().size() - 1).text();
        assertThat(asked).isEqualTo("어젯밤 잠은 잘 주무셨어요?");
        assertThat(asked).doesNotContain("길").doesNotContain("그날").doesNotContain("실종");
        assertThat(v.quick()).containsExactly("잘 잤어요", "그저 그래요", "잘 못 잤어요");
        // 같은 날 다시 열면 또 묻지 않는다
        buddy.say(1, "잘 잤어요");
        assertThat(buddy.open(1).quick()).isEmpty();
    }

    @Test
    void 힘든_날이_이틀이면_가족에게_상담_연결을_권하고_관제에는_내용이_없다() {
        profiles.saveConsent(1, null, null, true);
        long id = foundIncident();
        buddy.open(1);
        buddy.say(1, "잘 못 잤어요");
        mood.demoNextDay(1);
        buddy.open(1);
        var v = buddy.say(1, "입맛이 없어요");
        assertThat(v.messages().get(v.messages().size() - 1).text()).contains("자녀분들께도");
        IncidentView fam = incidents.view(id);
        assertThat(fam.timeline()).anyMatch(t -> t.text().startsWith("마음 체크 · 최근 2번 중 힘들다고 하신 날 2일 · 중구 정신건강복지센터 상담 연결을 권해요"));
        IncidentView ops = incidents.allForOps().stream().filter(x -> x.incidentId() == id).findFirst().orElseThrow();
        assertThat(ops.timeline()).noneMatch(t -> t.text().startsWith("마음 체크 · 최근"));
        assertThat(mood.status(1).alerted()).isTrue();
    }

    @Test
    void 안부_요약_동의가_없으면_자녀에게_보내지_않고_봄이가_직접_권한다() {
        long id = foundIncident();
        buddy.open(1);
        buddy.say(1, "잘 못 잤어요");
        mood.demoNextDay(1);
        buddy.open(1);
        var v = buddy.say(1, "입맛이 없어요");
        assertThat(v.messages().get(v.messages().size() - 1).text()).contains("정신건강복지센터에서 무료로");
        assertThat(incidents.view(id).timeline()).noneMatch(t -> t.text().startsWith("마음 체크 · 최근"));
    }

    @Test
    void 직접_쓴_말도_나눈다() {
        assertThat(MoodCheck.feel("잠을 통 못 잤어")).isEqualTo(MoodCheck.Feel.HARD);
        assertThat(MoodCheck.feel("그럭저럭")).isEqualTo(MoodCheck.Feel.SOSO);
        assertThat(MoodCheck.feel("푹 잤지")).isEqualTo(MoodCheck.Feel.GOOD);
        assertThat(MoodCheck.feel("안 좋아")).isEqualTo(MoodCheck.Feel.HARD);
    }
}
