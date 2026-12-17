package com.meonjeobom.incident;

import com.meonjeobom.incident.data.Profiles;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.time.LocalDate;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;

/** 시연 '민지는 직접': 민지(101) 행동은 대본이 하지 않고, 민수·민서는 민지가 앞 단계를 해야 따라온다 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class ManualReplayTest {
    @Autowired DemoReplay replay;
    @Autowired IncidentService incidents;
    @Autowired Profiles profiles;

    @BeforeEach
    void clean() { incidents.reset(); }

    IncidentView waitFor(Predicate<IncidentView> ok) throws InterruptedException {
        long sid = profiles.demoSeniorId();
        for (int i = 0; i < 150; i++) {
            var v = incidents.openView(sid);
            if (v.isPresent() && ok.test(v.get())) return v.get();
            Thread.sleep(100);
        }
        throw new AssertionError("기다려도 안 됨");
    }

    @Test
    void 민지_몫은_남겨두고_다른_자녀만_움직인다() throws Exception {
        replay.start("acute", 0, null, 101L);
        // 민수의 역할 거절은 대본대로 온다
        IncidentView v = waitFor(x -> x.timeline().stream().anyMatch(t -> t.who().equals("김민수")));
        long id = v.incidentId();
        Thread.sleep(500);
        v = incidents.view(id);
        assertThat(v.first().chosen()).as("병원은 민지가 직접 고른다").isNull();
        assertThat(v.timeline()).noneMatch(t -> t.who().equals("김민지"));
        assertThat(v.dischargeDate()).isNull();

        // 민지가 직접: 병원 → 퇴원 통보 → 투표
        incidents.chooseFirst(id, 101, v.first().items().get(0).name());
        incidents.await(id);
        incidents.discharge(id, 101, LocalDate.now().plusDays(5));
        incidents.await(id);
        var d = incidents.view(id).decisions().get(0);
        incidents.vote(id, d.decisionId(), 101, "B");
        assertThat(incidents.view(id).decisions().get(0).state()).as("한 명 투표로 정해짐").isEqualTo("DECIDED");

        // 결정이 나면 민수의 간병 기여가 따라온다 (민지 분담 요청 전이라 동의는 아직)
        waitFor(x -> x.timeline().stream().anyMatch(t -> t.who().equals("김민수") && t.text().contains("간병")));
        assertThat(incidents.view(id).timeline()).noneMatch(t -> t.who().equals("김민지") && t.text().contains("요청"));
        replay.start("acute", 0, 0, null); // 다음 재생이 앞 재생(기다리는 중)을 멈춘다
    }
}
