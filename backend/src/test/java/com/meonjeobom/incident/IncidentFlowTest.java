package com.meonjeobom.incident;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 시연 경로 그대로: 사고 열기 → 에이전트 → 역할 → 퇴원 통보 → 결정 → 분담 → 마감. 숫자는 demo/fracture.json 의 기준값 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true", "incident.one-vote=false"})
@AutoConfigureMockMvc
@DirtiesContext
class IncidentFlowTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired IncidentService incidents;
    @Autowired DemoReplay replay;

    @BeforeEach
    void clean() { incidents.reset(); }

    JsonNode post(String url, String body) throws Exception {
        return json.readTree(mvc.perform(MockMvcRequestBuildersPost(url, body)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    static org.springframework.test.web.servlet.RequestBuilder MockMvcRequestBuildersPost(String url, String body) {
        return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    AgentLane lane(IncidentView v, AgentKind k) { return v.agents().stream().filter(a -> a.agent() == k).findFirst().orElseThrow(); }

    @Test
    void 외상골절_처음부터_끝까지() throws Exception {
        // 사고 열기 (자녀 앱)
        JsonNode opened = post("/api/guardian/parents/1/incidents",
                "{\"guardianId\":101,\"type\":\"FRACTURE\",\"note\":\"이웃이 계단에서 넘어지셨다고 연락\"}");
        long id = opened.get("incidentId").asLong();
        assertThat(opened.get("typeLabel").asText()).isEqualTo("외상골절");
        // 이미 열려 있으면 409
        mvc.perform(MockMvcRequestBuildersPost("/api/guardian/parents/1/incidents", "{\"guardianId\":102,\"type\":\"ACUTE\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.incidentId").value(id));
        mvc.perform(MockMvcRequestBuildersPost("/api/guardian/parents/2/incidents", "{\"guardianId\":101,\"type\":\"ACUTE\"}"))
                .andExpect(status().isBadRequest()); // 남의 부모님

        incidents.await(id);
        IncidentView v = incidents.view(id);
        assertThat(v.running()).isFalse();
        assertThat(v.stage()).isEqualTo("CARE");
        assertThat(v.first().items()).hasSize(3);
        assertThat(v.first().items().get(0).detail()).contains("응급실 병상 4");
        for (AgentKind k : List.of(AgentKind.CARE, AgentKind.COST, AgentKind.ADMIN, AgentKind.MEDIATOR)) assertThat(lane(v, k).state()).isEqualTo(RunState.DONE);
        // 예방은 처음에 감지 보고만 하고(DONE), 재발 방지 단계는 퇴원 뒤에 돈다
        assertThat(lane(v, AgentKind.PREVENT).state()).isEqualTo(RunState.DONE);
        assertThat(lane(v, AgentKind.PREVENT).findings()).anyMatch(f -> f.text().startsWith("감지 경로 · 가족이 알림"));
        assertThat(v.orchestrator().steps()).filteredOn(x -> x.id().equals("prevent")).allMatch(x -> !x.state().equals("DONE"));
        assertThat(lane(v, AgentKind.COST).findings()).anyMatch(f -> f.text().startsWith("예상 총비용")).allMatch(f -> f.source() != null);
        assertThat(v.timeline()).anyMatch(t -> t.text().equals("담보 81개 중 5개 해당"));
        assertThat(v.medCard()).contains("아스피린");
        // 돈: 코드가 계산한 기준 숫자
        assertThat(v.money().facts().estimate()).isEqualTo(4_200_000);
        assertThat(v.money().facts().insuranceTotal()).isEqualTo(2_100_000);
        assertThat(v.money().facts().supportTotal()).isEqualTo(300_000);
        assertThat(v.money().facts().net()).isEqualTo(1_800_000);
        assertThat(v.money().split()).isNull(); // 요청 전엔 분담안 없음

        // 역할: 가까운 민지 현장, 먼 민수 서류, 민서 간병
        assertThat(v.roles()).extracting(RoleCard::suggested).containsExactly(101L, 102L, 103L);
        long r1 = v.roles().get(0).roleId(), r2 = v.roles().get(1).roleId();
        post("/api/guardian/incidents/" + id + "/first/choose", "{\"guardianId\":101,\"name\":\"" + v.first().items().get(0).name() + "\"}");
        post("/api/guardian/incidents/" + id + "/roles/" + r1 + "/accept", "{\"guardianId\":101}");
        JsonNode declined = post("/api/guardian/incidents/" + id + "/roles/" + r2 + "/decline", "{\"guardianId\":102,\"reason\":\"출장\"}");
        assertThat(declined.at("/roles/1/suggested").asLong()).isEqualTo(103);
        assertThat(declined.at("/roles/1/note").asText()).contains("민서님이 맡고");
        assertThat(declined.at("/roles/2/suggested").asLong()).isEqualTo(102); // 맞바꾸기: 민수에게 간병 일정을 제안
        post("/api/guardian/incidents/" + id + "/roles/" + r2 + "/accept", "{\"guardianId\":103}");
        mvc.perform(MockMvcRequestBuildersPost("/api/guardian/incidents/" + id + "/roles/" + r2 + "/accept", "{\"guardianId\":101}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("김민서 님이 맡았습니다"));

        // 퇴원 통보 → 다시 계획 → 결정 카드
        post("/api/guardian/incidents/" + id + "/discharge", "{\"guardianId\":101,\"date\":\"" + LocalDate.now().plusDays(4) + "\"}");
        incidents.await(id);
        v = incidents.view(id);
        assertThat(v.stage()).isEqualTo("DECIDING");
        assertThat(lane(v, AgentKind.PREVENT).state()).isEqualTo(RunState.DONE);
        DecisionCard d = v.decisions().get(0);
        assertThat(d.why()).contains("요양병원 제외");
        assertThat(d.options()).extracting(Option::burden).containsExactly(2_480_000L, 960_000L);
        assertThat(d.options().get(0).notes()).contains("간병인 일당 보장 안 됨");
        for (long g : List.of(101, 103)) post("/api/guardian/incidents/" + id + "/decisions/" + d.decisionId() + "/vote", "{\"guardianId\":" + g + ",\"option\":\"B\"}");
        assertThat(incidents.view(id).decisions().get(0).state()).isEqualTo("OPEN");
        JsonNode voted = post("/api/guardian/incidents/" + id + "/decisions/" + d.decisionId() + "/vote", "{\"guardianId\":102,\"option\":\"B\"}");
        assertThat(voted.at("/decisions/0/state").asText()).isEqualTo("DECIDED");
        assertThat(voted.at("/decisions/0/decided").asText()).isEqualTo("B");

        // 분담: 입원 실부담 180만 + 회복(B안) 96만 = 276만, 민수 간병 2일 반영 → 107 / 62 / 107 (B안이 정해질 때 중재가 먼저 낸 분담안을 방식 그대로 다시)
        post("/api/guardian/incidents/" + id + "/money/contributions", "{\"guardianId\":102,\"kind\":\"CARE_DAY\",\"days\":2}");
        JsonNode split = post("/api/guardian/incidents/" + id + "/money/split", "{\"guardianId\":101}");
        assertThat(split.at("/money/split/plan/0/amount").asLong()).isEqualTo(1_070_000);
        assertThat(split.at("/money/split/plan/1/amount").asLong()).isEqualTo(620_000);
        assertThat(split.at("/money/split/plan/2/amount").asLong()).isEqualTo(1_070_000);
        for (long g : List.of(101, 102)) post("/api/guardian/incidents/" + id + "/money/split/agree", "{\"guardianId\":" + g + "}");
        assertThat(incidents.view(id).money().split().state()).isEqualTo("PROPOSED");
        assertThat(post("/api/guardian/incidents/" + id + "/money/split/agree", "{\"guardianId\":103}").at("/money/split/state").asText()).isEqualTo("AGREED");

        // 마감: 담당은 역할을 맡은 사람
        v = incidents.view(id);
        assertThat(v.deadlines()).extracting(Deadline::title).contains("입원 수속", "장기요양 등급 신청 (퇴원 전)",
                "퇴원 · 집 간병인 시작", "퇴원환자 단기집중서비스 신청 (주민센터)", "실손 보험금 청구");
        assertThat(v.deadlines()).filteredOn(x -> x.title().equals("실손 보험금 청구")).allMatch(x -> x.owner() == 103L && x.source().label().contains("상법"));
        assertThat(v.deadlines()).filteredOn(x -> x.title().equals("퇴원 · 집 간병인 시작")).allMatch(x -> x.owner() == 102L);

        // 부모님 화면: 보험금은 보이고, 형제 분담·투표·기여는 없다
        String senior = mvc.perform(get("/api/senior/1/incident")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(senior).contains("보험에서 약 210만원이 나와요").contains("병원비는 자녀들이 정리했어요");
        assertThat(senior).doesNotContain("split").doesNotContain("votes").doesNotContain("contributions").doesNotContain("1070000").doesNotContain("decisions");

        // 관제(구청) 화면: 금액·보험·약·알레르기는 나가지 않는다
        String ops = mvc.perform(get("/api/ops/incidents")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(ops).contains("통합돌봄").doesNotContain("만원").doesNotContain("담보").doesNotContain("아스피린").doesNotContain("페니실린")
                .doesNotContain("실손 급여").doesNotContain("\"money\":{").doesNotContain("1070000");
        String opsAgents = mvc.perform(get("/api/ops/incidents/" + id + "/agents")).andReturn().getResponse().getContentAsString();
        assertThat(opsAgents).doesNotContain("만원").doesNotContain("아스피린");

        // 마무리하면 진행 중인 사고가 없다
        post("/api/guardian/incidents/" + id + "/close", "{\"guardianId\":101}");
        mvc.perform(get("/api/guardian/parents/1/incident")).andExpect(status().isNoContent());
        mvc.perform(get("/api/senior/1/incident")).andExpect(status().isNoContent());
    }

    @Test
    void 실종은_112가_첫_칸이고_비용과_치료를_건너뛴다() {
        IncidentView v = replay.runNow("missing", 20);   // 찾기 전까지
        assertThat(v.type()).isEqualTo("MISSING");
        assertThat(v.first().title()).contains("112");
        assertThat(v.first().items()).isNotEmpty();
        assertThat(lane(v, AgentKind.COST).state()).isEqualTo(RunState.SKIPPED);
        assertThat(lane(v, AgentKind.CARE).state()).isEqualTo(RunState.SKIPPED);
        assertThat(lane(v, AgentKind.ADMIN).state()).isEqualTo(RunState.DONE);
        assertThat(v.roles()).extracting(RoleCard::title).containsExactly("집 주변·시장 찾기", "경찰과 연락 유지", "자주 가시던 곳 전화");
        assertThat(v.roles()).extracting(RoleCard::suggested).containsExactly(101L, 102L, 103L);
        assertThat(v.roles()).allMatch(r -> r.state().equals("ACCEPTED"));
        assertThat(v.money()).isNull();
    }

    @Test
    void 시연_대본_재생은_실제_흐름과_같은_결과() {
        IncidentView v = replay.runNow("fracture");
        assertThat(v.type()).isEqualTo("FRACTURE"); // SOS 로 급성통증이 열렸다가 자녀가 종류를 바꿈
        assertThat(v.hospital()).isNotNull();
        assertThat(v.decisions().get(0).decided()).isEqualTo("B");
        assertThat(v.money().split().plan()).extracting(SplitShare::amount).containsExactly(1_070_000L, 620_000L, 1_070_000L);
        assertThat(v.money().split().agreed()).containsExactly(101L, 102L);
        assertThat(v.roles().get(1).assignee()).isEqualTo(103L);
        // 민수가 '주말 간병은 할 수 있어요' → 이번 주 간병 일정을 맡음 (역할 3개 모두 주인이 있음)
        assertThat(v.roles()).extracting(RoleCard::assignee).containsExactly(101L, 103L, 102L);
        assertThat(lane(v, AgentKind.MEDIATOR).headline()).doesNotContain("답 기다림");
    }

    @Test
    void 사고_초기화를_누르면_돌고_있던_시연_재생도_멈춘다() throws InterruptedException {
        replay.start("fracture", 1, null);          // 0초 SOS → 5초 외상골절로 바꿈
        Thread.sleep(1500);
        replay.stop();
        incidents.reset();
        Thread.sleep(6000);
        assertThat(incidents.openOf(1)).isEmpty();   // 멈추지 않으면 5초 대본이 새 사고를 연다
    }

    @Test
    void 실종_시연_대본은_찾은_뒤_비용이_배회감지기를_계산하고_역할을_마친다() {
        IncidentView v = replay.runNow("missing");
        assertThat(lane(v, AgentKind.COST).state()).isEqualTo(RunState.DONE);
        assertThat(v.roles()).extracting(RoleCard::state).containsOnly("DONE");
        // 중재: 형제가 나눠 찾은 수색 현황 브리핑 요약 (계획서 표 5 ④)
        AgentLane med = lane(v, AgentKind.MEDIATOR);
        assertThat(med.headline()).startsWith("수색 현황 브리핑").doesNotContain("서이 ");
        assertThat(med.findings()).anyMatch(f -> f.text().contains("찾아봤어요"));
        // 예방: 평소 범위(위치 공유 기록) 규칙
        assertThat(lane(v, AgentKind.PREVENT).findings()).anyMatch(f -> f.text().startsWith("평소 범위 · "));
        // 지문 사전등록이 돼 있으면 마감에 '등록하기'가 없다
        assertThat(v.deadlines()).extracting(Deadline::title).noneMatch(t -> t.startsWith("지문 등 사전등록"));
    }

    @Test
    void 인지장애_시연_대본은_세_역할을_모두_맡는다() {
        IncidentView v = replay.runNow("cognitive");
        assertThat(v.type()).isEqualTo("COGNITIVE");
        assertThat(v.roles()).extracting(RoleCard::title).containsExactly("치매안심센터 검진 모시고 가기", "장기요양 등급 신청", "평소와 달라진 점 적어 두기");
        assertThat(v.roles()).extracting(RoleCard::assignee).containsExactly(101L, 102L, 103L);
        assertThat(lane(v, AgentKind.PREVENT).state()).isEqualTo(RunState.DONE);
        assertThat(v.roles()).extracting(RoleCard::state).containsOnly("DONE");
        // 막 켠 두뇌 체조 칸에 추세(유지돼요 등)를 쓰지 않는다 · 사고 전 기록은 '사고 전 기록'으로
        assertThat(lane(v, AgentKind.CARE).headline()).doesNotContain("유지돼요").doesNotContain("좋아지고").doesNotContain("떨어졌어요");
    }

    @Test
    void 심리고립_시연_대본은_연락이_닿은_뒤_역할을_나눈다() {
        IncidentView v = replay.runNow("isolation");
        assertThat(v.type()).isEqualTo("ISOLATION");
        assertThat(v.roles()).extracting(RoleCard::title).containsExactly("이번 주 찾아뵙기", "매일 안부 전화 당번", CustomCare.OFFICE_ROLE);
        assertThat(v.roles()).extracting(RoleCard::assignee).containsExactly(101L, 102L, 103L);
        assertThat(lane(v, AgentKind.PREVENT).headline()).startsWith("다음엔 먼저 알아챌게요");
        assertThat(v.stage()).isEqualTo("CARE");   // 역할을 다 마치면 '가족 대응 중'에서 넘어감
        // 표 8 ⑤: 예방 에이전트가 위기 징후를 먼저 봄 → 무응답으로 서버가 엶 (가족이 열지 않음)
        assertThat(v.openedBy()).doesNotContain("김민");   // 가족이 아니라 서버(예방 에이전트)가 엶
        assertThat(lane(v, AgentKind.PREVENT).findings()).anyMatch(f -> f.text().startsWith("위기정보 2종"))
                .anyMatch(f -> f.text().startsWith("사고 전에 먼저 알렸어요"));
        assertThat(v.deadlines()).extracting(Deadline::title).anyMatch(t -> t.startsWith("노인맞춤돌봄 신청 · "));
        assertThat(v.roles()).extracting(RoleCard::state).containsOnly("DONE");
    }

    @Test
    void 급성통증_시연_대본도_끝까지_간다() {
        IncidentView v = replay.runNow("acute");
        assertThat(v.type()).isEqualTo("ACUTE"); // 부모님 '도와주세요' 그대로
        assertThat(v.hospital()).isNotNull();
        assertThat(v.timeline()).anyMatch(t -> t.text().contains("혈압약"));
        assertThat(v.roles().get(1).assignee()).isEqualTo(103L);
        // 민수가 '주말 간병은 할 수 있어요' → 이번 주 간병 일정을 맡음 (역할 3개 모두 주인이 있음)
        assertThat(v.roles()).extracting(RoleCard::assignee).containsExactly(101L, 103L, 102L);
        assertThat(lane(v, AgentKind.MEDIATOR).headline()).doesNotContain("답 기다림");
        assertThat(v.decisions().get(0).decided()).isEqualTo("B");
        assertThat(v.money().split().agreed()).containsExactly(101L, 102L);
    }

    @Test
    void 동의하지_않은_항목은_서버가_쓰지_않는다() throws Exception {
        mvc.perform(put("/api/senior/1/consent").contentType(MediaType.APPLICATION_JSON).content("{\"insurance\":false,\"health\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.basic").value(true)).andExpect(jsonPath("$.insurance").value(false));
        mvc.perform(get("/api/guardian/parents/1/insurance")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/guardian/parents/1/health")).andExpect(status().isBadRequest());
        long id = post("/api/guardian/parents/1/incidents", "{\"guardianId\":101,\"note\":\"집에서 미끄러져 넘어지셨어요\"}").get("incidentId").asLong();
        incidents.await(id);
        IncidentView v = incidents.view(id);
        assertThat(v.type()).isEqualTo("FRACTURE"); // 메모에서 종류를 읽음
        assertThat(v.money().facts().insuranceTotal()).isZero();
        assertThat(v.money().facts().net()).isEqualTo(3_900_000);
        assertThat(v.medCard()).isNull();
    }

    @Test
    void 부모님_도와주세요는_급성통증으로_열린다() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/senior/1/sos")).andExpect(status().isOk());
        IncidentView v = incidents.openView(1).orElseThrow();
        assertThat(v.type()).isEqualTo("ACUTE");
        assertThat(v.openedBy()).isEqualTo("부모님 앱");
        incidents.await(v.incidentId());
    }

    @Test
    void 안부전화_무응답이면_심리고립_사고가_열린다() throws Exception {
        post("/api/ops/reset", "{}"); // 앞 테스트가 연 확인 건을 지운다
        post("/api/calls/1/result", "{\"answered\":false}");
        IncidentView v = incidents.openView(1).orElseThrow();
        incidents.await(v.incidentId());
        v = incidents.view(v.incidentId());
        assertThat(v.type()).isEqualTo("ISOLATION");
        assertThat(v.first().items()).hasSize(4); // 연락 사다리: 0 다른 생존 신호 → 자녀 → 주민센터 → 119
        assertThat(v.openedBy()).isEqualTo("AI 안부전화");
    }

    @Test
    void 통화_요약_동의가_없으면_통화_내용은_보내지_않는다() throws Exception {
        mvc.perform(get("/api/guardian/parents/1/calls")).andExpect(status().isOk()); // 기본: callSummary false → 내용 없이 목록만
        mvc.perform(get("/api/guardian/parents/1/consent")).andExpect(jsonPath("$.callSummary").value(false));
    }
}
