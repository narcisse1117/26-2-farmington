package com.meonjeobom.incident;

import com.meonjeobom.incident.Incident.StepLog;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.engine.Playbook;
import com.meonjeobom.incident.engine.PlaybookRunner;
import com.meonjeobom.incident.engine.Tool;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** 엔진만 본다: 가짜 도구(잠깐 자고 한 줄 돌려줌)로 순서·동시 실행·건너뛰기·실패를 확인 */
class PlaybookRunnerTest {

    static Incident incident(IncidentType type) {
        var family = List.of(new Guardian(101, "김민지", "딸", "서울 마포구", 37.56, 126.90));
        var consent = new Consent(true, true, true, false, Consent.NOTICE, null);
        return new Incident(1, type, new SeniorInfo(1, "김순자 어머님", "중구", 37.56, 127.0), family, 101, "", null,
                consent, Health.empty(), List.of());
    }

    /** 모든 도구 이름에 같은 가짜 도구를 준다 */
    static Map<String, Tool> fakeTools(long sleepMs, Set<String> failing) {
        Tool fake = inc -> { sleep(sleepMs); return Tool.Result.of("가짜 결과"); };
        Tool bad = inc -> { throw new IllegalStateException("일부러 실패"); };
        Map<String, Tool> m = new HashMap<>();
        for (IncidentType t : IncidentType.values())
            for (var s : Playbook.load(t).steps()) for (String name : s.tools()) m.put(name, failing.contains(name) ? bad : fake);
        return m;
    }

    static void sleep(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }

    static StepLog log(Incident inc, String step) {
        return inc.stepLog.stream().filter(l -> l.stepId().equals(step)).findFirst().orElseThrow();
    }

    @Test
    void 골절은_첫_칸이_끝난_뒤_비용_행정_치료가_동시에_돌고_중재는_그_뒤() throws Exception {
        Incident inc = incident(IncidentType.FRACTURE);
        AtomicInteger changes = new AtomicInteger();
        var runner = new PlaybookRunner(fakeTools(200, Set.of()), i -> changes.incrementAndGet(), null);
        runner.run(inc, Playbook.load(IncidentType.FRACTURE), Playbook.OPEN).get(20, TimeUnit.SECONDS);

        StepLog detect = log(inc, "detect"), first = log(inc, "first"), cost = log(inc, "cost"), admin = log(inc, "admin"), care = log(inc, "care"), mediate = log(inc, "mediate");
        // 예방 에이전트의 감지 보고가 먼저, 그다음 첫 칸
        assertThat(first.start()).isAfterOrEqualTo(detect.end());
        // 첫 칸이 끝나기 전엔 아무도 시작하지 않는다
        for (StepLog l : List.of(cost, admin, care)) assertThat(l.start()).isAfterOrEqualTo(first.end());
        // 세 단계가 겹쳐서 돈다: 가장 늦게 시작한 시각 < 가장 먼저 끝난 시각
        var latestStart = Collections.max(List.of(cost.start(), admin.start(), care.start()));
        var earliestEnd = Collections.min(List.of(cost.end(), admin.end(), care.end()));
        assertThat(latestStart).isBefore(earliestEnd);
        // 중재는 셋이 다 끝난 뒤
        for (StepLog l : List.of(cost, admin, care)) assertThat(mediate.start()).isAfterOrEqualTo(l.end());
        // 퇴원 뒤 단계는 아직 돌지 않는다
        assertThat(inc.steps()).doesNotContainKey("decide");
        assertThat(inc.lanes()).allMatch(l -> l.state() == RunState.DONE); // 예방은 감지 보고까지
        // 단계마다 시작·끝 두 번씩 바뀜 알림 (감지·첫 칸·비용·행정·치료·중재 6단계)
        assertThat(changes.get()).isEqualTo(12);
    }

    @Test
    void 퇴원_통보가_오면_퇴원_단계만_다시_돈다() throws Exception {
        Incident inc = incident(IncidentType.FRACTURE);
        var runner = new PlaybookRunner(fakeTools(50, Set.of()), null, null);
        Playbook pb = Playbook.load(IncidentType.FRACTURE);
        runner.run(inc, pb, Playbook.OPEN).get(20, TimeUnit.SECONDS);
        int before = inc.stepLog.size();
        runner.run(inc, pb, "DISCHARGE").get(20, TimeUnit.SECONDS);
        assertThat(inc.stepLog.subList(before, inc.stepLog.size())).extracting(StepLog::stepId)
                .containsExactlyInAnyOrder("admin_discharge", "care_discharge", "cost_discharge", "decide", "prevent");
        assertThat(log(inc, "decide").start()).isAfterOrEqualTo(log(inc, "care_discharge").end());
        assertThat(log(inc, "prevent").start()).isAfterOrEqualTo(log(inc, "decide").end());
        assertThat(inc.lane(AgentKind.PREVENT).state()).isEqualTo(RunState.DONE);
    }

    @Test
    void 실종은_비용과_치료를_건너뛴다() throws Exception {
        Incident inc = incident(IncidentType.MISSING);
        new PlaybookRunner(fakeTools(20, Set.of()), null, null)
                .run(inc, Playbook.load(IncidentType.MISSING), Playbook.OPEN).get(20, TimeUnit.SECONDS);
        assertThat(inc.lane(AgentKind.COST).state()).isEqualTo(RunState.SKIPPED);
        assertThat(inc.lane(AgentKind.CARE).state()).isEqualTo(RunState.SKIPPED);
        assertThat(inc.lane(AgentKind.ADMIN).state()).isEqualTo(RunState.DONE);
        assertThat(inc.lane(AgentKind.MEDIATOR).state()).isEqualTo(RunState.DONE);
    }

    @Test
    void 한_단계가_실패해도_나머지는_끝까지_간다() throws Exception {
        Incident inc = incident(IncidentType.FRACTURE);
        new PlaybookRunner(fakeTools(20, Set.of("supportPrograms")), null, null)
                .run(inc, Playbook.load(IncidentType.FRACTURE), Playbook.OPEN).get(20, TimeUnit.SECONDS);
        assertThat(inc.steps().get("admin")).isEqualTo(RunState.FAILED);
        assertThat(inc.lane(AgentKind.ADMIN).state()).isEqualTo(RunState.FAILED);
        assertThat(inc.steps().get("cost")).isEqualTo(RunState.DONE);
        assertThat(inc.steps().get("mediate")).isEqualTo(RunState.DONE);
    }

    @Test
    void 플레이북_다섯_개가_모두_읽힌다() {
        for (IncidentType t : IncidentType.values()) {
            Playbook pb = Playbook.load(t);
            assertThat(pb.type()).isEqualTo(t);
            assertThat(pb.stepsOn(Playbook.OPEN)).isNotEmpty();
            // 맨 앞은 예방 에이전트의 감지 보고, 그 뒤가 막는 첫 칸
            assertThat(pb.stepsOn(Playbook.OPEN).get(0).agent()).isEqualTo(AgentKind.PREVENT);
            assertThat(pb.stepsOn(Playbook.OPEN).get(1).blocking()).isTrue();
            assertThat(pb.stepsOn(Playbook.OPEN).get(1).needs()).containsExactly("detect");
        }
    }

    @Test
    void 선택_도구는_에이전트가_고르고_후보_밖_이름은_버리며_못_고르면_전부() throws Exception {
        Incident inc = incident(IncidentType.FRACTURE);
        Set<String> ran = java.util.concurrent.ConcurrentHashMap.newKeySet();
        Map<String, Tool> tools = new HashMap<>();
        fakeTools(0, Set.of()).keySet().forEach(n -> tools.put(n, x -> { ran.add(n); return Tool.Result.of("가짜 결과"); }));
        var runner = new PlaybookRunner(tools, null, null);
        runner.picker((i, a, c) -> List.of(new PlaybookRunner.ToolPicker.Pick("durElderly", "약을 드셔서"), new PlaybookRunner.ToolPicker.Pick("rm -rf", "x")));
        runner.run(inc, Playbook.load(IncidentType.FRACTURE), "DISCHARGE").get(20, TimeUnit.SECONDS);
        assertThat(ran).contains("durElderly", "recoveryWatch", "nextEntrance").doesNotContain("homeHazards", "accidentSpots", "rm -rf");
        assertThat(inc.trace()).anyMatch(t -> t.kind().equals("PICK") && t.text().equals("Gemini가 고름: 약 점검 (DUR) · 약을 드셔서"));
        assertThat(inc.trace()).anyMatch(t -> t.kind().equals("PICK") && t.text().startsWith("이번엔 안 씀: 집 낙상 위험"));

        // 못 고르면(null) 전부
        Incident inc2 = incident(IncidentType.FRACTURE);
        ran.clear();
        runner.picker((i, a, c) -> null);
        runner.run(inc2, Playbook.load(IncidentType.FRACTURE), "DISCHARGE").get(20, TimeUnit.SECONDS);
        assertThat(ran).contains("homeHazards", "durElderly", "accidentSpots");
        assertThat(inc2.trace()).anyMatch(t -> t.kind().equals("PICK") && t.text().startsWith("선택 도구 3개 모두 씀"));
    }
}
