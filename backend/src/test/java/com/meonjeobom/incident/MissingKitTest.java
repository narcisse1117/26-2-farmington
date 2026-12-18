package com.meonjeobom.incident;

import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 안전실종 행정 (계획서 표 8 ④): 112 신고 정보 한 장 · 실종경보 발령 확인 · 지문 사전등록 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class MissingKitTest {
    @Autowired IncidentService incidents;
    @Autowired MissingKit kit;

    @BeforeEach
    void clean() { incidents.reset(); kit.reset(); }

    @Test
    void 행정_에이전트가_신고_정보_한_장을_만들고_관제에_보일_줄에는_개인정보가_없다() {
        long id = incidents.open(1, 101, IncidentType.MISSING, "집에 안 계세요", null).incidentId();
        incidents.await(id);
        IncidentView v = incidents.view(id);
        AgentLane admin = v.agents().stream().filter(a -> a.agent() == AgentKind.ADMIN).findFirst().orElseThrow();
        assertThat(admin.findings()).anyMatch(f -> f.text().startsWith("112에 불러 줄 신고 정보 한 장") && f.text().contains("오늘 옷차림"))
                .anyMatch(f -> f.text().startsWith("지문 등 사전등록이 돼 있어요"));
        // 에이전트 줄(관제에도 보임)에는 이름·약·옷차림 값이 들어가지 않는다
        assertThat(admin.findings()).noneMatch(f -> f.text().contains(v.seniorName()) || f.text().contains("지팡이"));

        MissingKit.Sheet s = kit.sheet(id, 101);
        assertThat(s.lines()).anyMatch(l -> l.label().equals("이름") && l.value().equals(v.seniorName()));
        assertThat(s.lines()).anyMatch(l -> l.label().equals("오늘 옷차림") && l.blank() && "clothes".equals(l.key()));
        assertThat(s.fingerprint()).isTrue();
        assertThat(s.example()).isTrue();
        assertThat(s.sms()).startsWith("[실종 신고] 김순자(어머니)").contains("지문 사전등록 됨");
    }

    @Test
    void 가족이_옷차림을_채우면_빈칸이_줄고_문자에_들어가며_기록에_남는다() {
        long id = incidents.open(1, 101, IncidentType.MISSING, "집에 안 계세요", null).incidentId();
        incidents.await(id);
        int before = kit.sheet(id, 101).blanks();
        Map<String, Object> body = new HashMap<>();
        body.put("clothes", "회색 패딩, 검은 바지, 흰 운동화");
        body.put("fingerprint", false);
        MissingKit.Sheet s = kit.save(id, 102, body);
        assertThat(s.blanks()).isEqualTo(before - 1);
        assertThat(s.sms()).contains("옷차림: 회색 패딩, 검은 바지, 흰 운동화").doesNotContain("지문 사전등록 됨");
        assertThat(s.fingerprint()).isFalse();
        assertThat(incidents.view(id).timeline()).anyMatch(t -> t.text().startsWith("실종 신고 정보에 오늘 옷차림·지문 사전등록 안 됨을 적었어요"));
    }

    @Test
    void 경보_발령_흉내는_찾는_중인_실종_사고에만_가족_모두에게_한_번() {
        long id = incidents.open(1, 101, IncidentType.MISSING, "집에 안 계세요", null).incidentId();
        incidents.await(id);
        assertThat(kit.sheet(id, 101).amber().issued()).isFalse();
        assertThat(kit.demoIssue()).isEqualTo(1);
        assertThat(kit.demoIssue()).isZero(); // 두 번 알리지 않는다
        MissingKit.Sheet s = kit.sheet(id, 101);
        assertThat(s.amber().issued()).isTrue();
        assertThat(s.amber().text()).startsWith("(시연) ").contains("김순자 어머님 건인지 112에 확인해 주세요");
        assertThat(incidents.view(id).timeline()).anyMatch(t -> t.who().equals("MEDIATOR") && t.text().startsWith("실종경보 소식을 가족 모두에게"));
    }

    @Test
    void 다른_사고나_다른_가족은_볼_수_없다() {
        long acute = incidents.open(1, 101, IncidentType.ACUTE, "머리가 아프대요", null).incidentId();
        incidents.await(acute);
        assertThatThrownBy(() -> kit.sheet(acute, 101)).isInstanceOf(CareException.class);
        incidents.reset();
        long id = incidents.open(1, 101, IncidentType.MISSING, "집에 안 계세요", null).incidentId();
        incidents.await(id);
        assertThatThrownBy(() -> kit.sheet(id, 999)).isInstanceOf(CareException.class);
    }

    @Test
    void 찾은_뒤_비용_에이전트가_배회감지기_본인부담을_계산하고_관제에는_금액이_가지_않는다() {
        long id = incidents.open(1, 101, IncidentType.MISSING, "집에 안 계세요", null).incidentId();
        incidents.await(id);
        AgentLane admin = incidents.view(id).agents().stream().filter(a -> a.agent() == AgentKind.ADMIN).findFirst().orElseThrow();
        assertThat(admin.findings()).anyMatch(f -> f.text().contains("통합관제센터 CCTV") && f.text().contains("대 · 112 신고 때"));

        incidents.found(id, 101, false);
        incidents.await(id);
        AgentLane cost = incidents.view(id).agents().stream().filter(a -> a.agent() == AgentKind.COST).findFirst().orElseThrow();
        // 공단 고시 대여금액 9,600원 → 15% 1,440원 (10원 단위 반올림)
        assertThat(cost.findings()).anyMatch(f -> f.text().startsWith("중구에서 배회감지기를 대여해 쓰시는 분 4명 (GPS형 2 · 매트형 2) · 서울 전체 293명 · 2023년 기준"));
        assertThat(cost.findings()).anyMatch(f -> f.text().startsWith("배회감지기(GPS) 복지용구 대여 5개 제품 · 월 9,600원~21,300원"))
                .anyMatch(f -> f.text().contains("본인부담 일반 15% 월 1,440원~3,200원"))
                .anyMatch(f -> f.text().contains("이동통신요금감면"));
        assertThat(cost.headline()).contains("1,440원");
        AgentLane opsCost = incidents.allForOps().stream().filter(v -> v.incidentId() == id).findFirst().orElseThrow()
                .agents().stream().filter(a -> a.agent() == AgentKind.COST).findFirst().orElseThrow();
        assertThat(opsCost.findings()).isEmpty();
    }
}
