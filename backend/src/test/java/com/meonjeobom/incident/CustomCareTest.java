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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 심리고립 행정 (계획서 표 8 ⑤): 노인맞춤돌봄 신청 준비 → 가족은 누가 갈지만 → 신청 → 방문 조사 → 선정 → 생활지원사 첫 방문 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class CustomCareTest {
    @Autowired IncidentService incidents;
    @Autowired CustomCare care;
    @Autowired BuddyService buddy;
    @Autowired com.meonjeobom.incident.data.GeoData geo;

    @BeforeEach
    void clean() { incidents.reset(); buddy.reset(); }

    /** 고립 사고를 열고 연락이 닿아 행정 에이전트까지 돈 상태 */
    long reachedIsolation() {
        long id = incidents.open(1, 101, IncidentType.ISOLATION, "사흘째 전화를 안 받으세요", null).incidentId();
        incidents.await(id);
        incidents.reached(id, 102);
        incidents.await(id);
        return id;
    }

    @Test
    void 행정_에이전트가_대상_주민센터_담당기관을_찾고_신청서를_채워_둔다() {
        long id = reachedIsolation();
        AgentLane admin = incidents.view(id).agents().stream().filter(a -> a.agent() == AgentKind.ADMIN).findFirst().orElseThrow();
        assertThat(admin.headline()).startsWith("노인맞춤돌봄 신청 준비 끝");
        assertThat(admin.findings()).anyMatch(f -> f.text().startsWith("노인맞춤돌봄 대상 · 만 65세 이상"))
                .anyMatch(f -> f.text().startsWith("신청 · ") && f.text().matches(".*(주민센터|행정복지센터).*") && f.text().contains("신청서는 채워 뒀어요"))
                .anyMatch(f -> f.text().startsWith("생활지원사 · ") && f.text().contains("중구 노인맞춤돌봄 담당"));
        CustomCare.View v = care.view(id);
        assertThat(v.stage()).isEqualTo("PREP");
        assertThat(v.office()).matches(".*(주민센터|행정복지센터)");
        assertThat(v.steps()).extracting(CustomCare.Step::state).containsExactly("NOW", "NEXT", "NEXT", "NEXT", "NEXT");
        assertThat(incidents.forms(id)).anyMatch(f -> f.formId().equals(CustomCare.FORM));
    }

    @Test
    void 가족은_누가_갈지만_누르고_마감과_신청서가_따라간다() {
        long id = reachedIsolation();
        CustomCare.View v = care.apply(id, 101, 103L);
        assertThat(v.stage()).isEqualTo("APPLYING");
        assertThat(v.assigneeName()).isEqualTo("김민서");
        assertThat(java.time.LocalDate.parse(v.applyDate()).getDayOfWeek().getValue()).isLessThan(6); // 평일
        IncidentView iv = incidents.view(id);
        assertThat(iv.deadlines()).anyMatch(d -> d.title().startsWith("노인맞춤돌봄 신청 · ") && d.owner() == 103L && !d.done());

        assertThatThrownBy(() -> care.applied(id, 999)).isInstanceOf(CareException.class);
        v = care.applied(id, 103);
        assertThat(v.stage()).isEqualTo("SENT");
        assertThat(v.steps()).extracting(CustomCare.Step::state).containsExactly("DONE", "DONE", "NOW", "NEXT", "NEXT");
        assertThat(incidents.view(id).deadlines()).anyMatch(d -> d.title().startsWith("노인맞춤돌봄 신청 · ") && d.done());
        assertThat(incidents.forms(id)).anyMatch(f -> f.formId().equals(CustomCare.FORM) && "김민서".equals(f.submittedBy()));
        assertThatThrownBy(() -> care.apply(id, 101, null)).hasMessageContaining("이미 신청");
    }

    @Test
    void 선정되면_첫_방문_마감이_생기고_봄이가_어머님께_한_번_알린다() {
        long id = reachedIsolation();
        care.demoNext();                                   // 누가 갈지
        care.demoNext();                                   // 신청했어요
        care.demoNext();                                   // 방문 조사
        CustomCare.View v = care.demoNext();               // 선정
        assertThat(v.stage()).isEqualTo("SELECTED");
        assertThat(v.visitDate()).isNotNull();
        assertThat(incidents.view(id).deadlines()).anyMatch(d -> d.title().startsWith("생활지원사 첫 방문"));

        var chat = buddy.open(1).messages();
        assertThat(chat).anyMatch(m -> m.text().contains("생활지원사 선생님이 처음 찾아오세요") && m.text().contains("신분증"));
        buddy.reset();
        assertThat(buddy.open(1).messages()).noneMatch(m -> m.text().contains("생활지원사"));   // 한 번만

        v = care.demoNext();
        assertThat(v.stage()).isEqualTo("VISIT");
        assertThat(v.steps()).allMatch(s -> s.state().equals("DONE"));
    }

    @Test
    void 관제에는_단계만_가고_주민센터_날짜_사람은_가족에게만() {
        long id = reachedIsolation();
        care.apply(id, 101, 102L);
        IncidentView ops = incidents.allForOps().stream().filter(x -> x.incidentId() == id).findFirst().orElseThrow();
        assertThat(ops.timeline()).noneMatch(t -> t.text().startsWith("맞춤돌봄 · "));
        assertThat(ops.timeline()).anyMatch(t -> t.text().startsWith("노인맞춤돌봄 진행 1/4"));
        assertThat(incidents.view(id).timeline()).anyMatch(t -> t.text().startsWith("맞춤돌봄 · ") && t.text().contains("신청하러 가요"));
    }

    @Test
    void 이름_뒤에_괄호가_붙은_주민센터도_찾고_괄호는_뗀다() {
        // 강남구 주민센터는 한파쉼터 목록에 "개포1동주민센터(1층민원실)"처럼 올라 있다
        var office = geo.nearestOffice(37.48314, 127.05887);
        assertThat(office.name()).isEqualTo("개포1동주민센터");
        assertThat(office.km()).isLessThan(0.1);
    }

    @Test
    void 다른_사고에는_맞춤돌봄_칸이_없다() {
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "넘어지셨어요", null).incidentId();
        incidents.await(id);
        assertThat(care.view(id).stage()).isNull();
        assertThatThrownBy(() -> care.apply(id, 101, null)).isInstanceOf(CareException.class);
    }
}
