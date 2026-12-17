package com.meonjeobom.incident;

import com.meonjeobom.buddy.BuddyService;
import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 심리고립 치료·회복 (계획서 표 8 ⑤): 봄이가 좋아하시는 걸 여쭤봄 → 가까운 복지관 권함 → 어머님 좋아요 → 자녀가 물어보기 → 첫 방문 같이 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class SocialMatchTest {
    @Autowired IncidentService incidents;
    @Autowired SocialMatch social;
    @Autowired BuddyService buddy;
    @Autowired CustomCare customCare;

    @BeforeEach
    void clean() { incidents.reset(); buddy.reset(); }

    long reachedIsolation() {
        long id = incidents.open(1, 101, IncidentType.ISOLATION, "사흘째 전화를 안 받으세요", null).incidentId();
        incidents.await(id);
        incidents.reached(id, 102);
        incidents.await(id);
        return id;
    }

    static final java.util.regex.Pattern SCARY = java.util.regex.Pattern.compile("고립|고독|외로");

    @Test
    void 치료회복_에이전트가_가까운_복지관과_경로당을_찾는다() {
        long id = reachedIsolation();
        AgentLane care = incidents.view(id).agents().stream().filter(a -> a.agent() == AgentKind.CARE).findFirst().orElseThrow();
        assertThat(care.headline()).startsWith("가까운 복지관 · 경로당 3곳");
        assertThat(care.findings()).anyMatch(f -> f.text().startsWith("복지관 · ") && f.text().contains("km"))
                .anyMatch(f -> f.text().startsWith("경로당 · "));
        SocialMatch.View v = social.view(id);
        assertThat(v.stage()).isNull();
        assertThat(v.nearby()).hasSize(3).allMatch(p -> p.km() <= SocialMatch.MAX_KM);
        assertThat(v.like()).isNull();
        assertThat(v.steps()).extracting(SocialMatch.Step::state).containsExactly("NOW", "NEXT", "NEXT", "NEXT");
    }

    @Test
    void 봄이가_여쭤보고_어머님이_좋다고_하시면_자녀에게_간다() {
        long id = reachedIsolation();
        var open = buddy.open(1);
        assertThat(open.messages()).anyMatch(m -> m.text().equals(SocialMatch.QUESTION));
        assertThat(open.quick()).hasSize(5).contains("노래 부르기", "잘 모르겠어요");

        var offer = buddy.say(1, "노래 부르기");
        String text = offer.messages().get(offer.messages().size() - 1).text();
        assertThat(text).contains("노래 교실이 있는지 알아봐 드릴까요?").contains("복지관");
        assertThat(offer.quick()).containsExactly("좋아요", "다음에요");
        assertThat(social.view(id).like()).isNull();                 // 좋아요 전에는 자녀에게 안 보인다

        buddy.say(1, "좋아요");
        SocialMatch.View v = social.view(id);
        assertThat(v.stage()).isEqualTo("WANTS");
        assertThat(v.like()).isEqualTo("노래 부르기");
        assertThat(v.place()).isNotNull();
        assertThat(v.callScript()).contains("노래 교실");
        assertThat(v.steps()).extracting(SocialMatch.Step::state).containsExactly("DONE", "NOW", "NEXT", "NEXT");

        for (var m : buddy.open(1).messages()) assertThat(SCARY.matcher(m.text()).find()).as(m.text()).isFalse();
        assertThat(SCARY.matcher(v.toString()).find()).isFalse();
    }

    @Test
    void 자녀가_물어보고_프로그램을_적으면_첫_방문_마감과_봄이_알림() {
        long id = reachedIsolation();
        buddy.open(1);
        buddy.say(1, "사람들이랑 이야기");
        buddy.say(1, "좋아요");
        assertThatThrownBy(() -> social.found(id, 101, "목요일 10시")).isInstanceOf(CareException.class);

        SocialMatch.View v = social.take(id, 103);
        assertThat(v.assigneeName()).isEqualTo("김민서");
        IncidentView iv = incidents.view(id);
        assertThat(iv.deadlines()).anyMatch(d -> d.title().startsWith("복지관에 물어보기 · ") && d.owner() == 103L && !d.done());

        v = social.found(id, 103, "목요일 10시 이야기 모임 (무료)");
        assertThat(v.program()).isEqualTo("목요일 10시 이야기 모임 (무료)");
        iv = incidents.view(id);
        assertThat(iv.deadlines()).anyMatch(d -> d.title().startsWith("복지관에 물어보기 · ") && d.done())
                .anyMatch(d -> d.title().startsWith("첫 방문 같이 가기 · ") && d.dueLabel().equals("목요일 10시 이야기 모임 (무료)"));

        buddy.reset();
        var chat = buddy.open(1).messages();
        assertThat(chat).anyMatch(m -> m.text().contains("목요일 10시 이야기 모임") && m.text().contains("김민서 님이 처음엔 같이 가 드린대요"));
        buddy.reset();
        assertThat(buddy.open(1).messages()).noneMatch(m -> m.text().contains("목요일 10시"));   // 한 번만

        v = social.joined(id, 103);
        assertThat(v.steps()).allMatch(s -> s.state().equals("DONE"));
    }

    @Test
    void 물어보는_동안은_복지관에_물어보기가_진행_중() {
        long id = reachedIsolation();
        buddy.open(1);
        buddy.say(1, "노래 부르기");
        buddy.say(1, "좋아요");
        SocialMatch.View v = social.take(id, 101);
        assertThat(v.steps()).extracting(SocialMatch.Step::state).containsExactly("DONE", "NOW", "NEXT", "NEXT");
        v = social.found(id, 101, "화요일 체조");
        assertThat(v.steps()).extracting(SocialMatch.Step::state).containsExactly("DONE", "DONE", "DONE", "NOW");
    }

    @Test
    void 다음에요_하시면_오늘은_다시_안_묻고_관제에는_진행만() {
        long id = reachedIsolation();
        buddy.open(1);
        buddy.say(1, "산책·체조");
        var later = buddy.say(1, "다음에요");
        assertThat(later.messages().get(later.messages().size() - 1).text()).contains("나중에");
        assertThat(social.view(id).stage()).isEqualTo("LATER");
        buddy.reset();
        assertThat(buddy.open(1).messages()).noneMatch(m -> m.text().equals(SocialMatch.QUESTION));

        social.demoAsk(1);                                    // 시연: 다시 여쭤보게
        buddy.reset();
        assertThat(buddy.open(1).messages()).anyMatch(m -> m.text().equals(SocialMatch.QUESTION));
        buddy.say(1, "새로 배우기");
        buddy.say(1, "좋아요");
        social.take(id, 101);
        IncidentView ops = incidents.allForOps().stream().filter(x -> x.incidentId() == id).findFirst().orElseThrow();
        assertThat(ops.timeline()).noneMatch(t -> t.text().startsWith("복지관 · "));
        assertThat(ops.timeline()).anyMatch(t -> t.text().startsWith("복지관 연결 진행 1/3"));
        assertThat(ops.timeline()).anyMatch(t -> t.text().startsWith("복지관 연결 진행 2/3"));
    }

    @Test
    void 중재_역할_카드_주민센터_복지관_담당이_두_카드의_기본_담당() {
        long id = reachedIsolation();
        RoleCard role = incidents.view(id).roles().stream().filter(r -> r.title().equals(CustomCare.OFFICE_ROLE)).findFirst().orElseThrow();
        CustomCare.Owner o = social.view(id).owner();
        assertThat(o.id()).isEqualTo(role.suggested());
        assertThat(o.accepted()).isFalse();
        assertThat(social.view(id).steps().get(1).detail()).contains("제안했어요");

        incidents.acceptRole(id, role.roleId(), role.suggested());
        assertThat(social.view(id).owner().accepted()).isTrue();
        assertThat(social.view(id).steps().get(1).detail()).isEqualTo(role.suggestedName() + " 님이 주민센터·복지관 담당이에요");
        assertThat(customCare.view(id).owner().id()).isEqualTo(role.suggested());
        assertThat(customCare.demoNext().assignee()).isEqualTo(role.suggested());   // 시연: 담당이 신청하러 감
    }

    @Test
    void 다른_사고에는_묻지_않는다() {
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "넘어지셨어요", null).incidentId();
        incidents.await(id);
        assertThat(buddy.open(1).messages()).noneMatch(m -> m.text().equals(SocialMatch.QUESTION));
        assertThat(SocialMatch.like("트로트 들을 때").label()).isEqualTo("노래 교실");
        assertThat(List.of(SocialMatch.like("모르겠네").button())).containsExactly("잘 모르겠어요");
        assertThat(Ko.iGa("목요일 10시 노래교실 (무료)")).endsWith("(무료)이");
        assertThat(Ko.iGa("화요일 체조")).isEqualTo("화요일 체조가");
    }
}
