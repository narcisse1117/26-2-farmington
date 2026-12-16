package com.meonjeobom.state;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.meonjeobom.incident.IncidentService;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.IncidentType;
import com.meonjeobom.incident.data.Profiles;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 서버를 다시 켜도 사고·동의가 남는다: 저장(flush) → 메모리를 비움 → 되살림(restore) → 화면이 같다 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true", "app.state.persist=true",
        "spring.datasource.url=jdbc:h2:mem:statetest;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"})
@DirtiesContext
class StateStoreTest {
    @Autowired IncidentService incidents;
    @Autowired Profiles profiles;
    @Autowired StateStore store;
    @Autowired ObjectMapper json;

    @SuppressWarnings("unchecked")
    void forgetIncidents() throws Exception {
        for (String name : new String[]{"incidents", "running"}) {
            var f = IncidentService.class.getDeclaredField(name);
            f.setAccessible(true);
            ((Map<Long, ?>) f.get(incidents)).clear();
        }
    }

    String plain(IncidentView v) throws Exception { return json.writeValueAsString(v).replace("\"running\":true", "\"running\":false"); }

    @Test
    void 저장한_사고와_동의가_되살아난다() throws Exception {
        incidents.reset();
        long id = incidents.open(1, 101, IncidentType.FRACTURE, "넘어지셨어요", null).incidentId();
        incidents.await(id);
        var roles = incidents.view(id).roles();
        incidents.acceptRole(id, roles.get(0).roleId(), 101);
        incidents.declineRole(id, roles.get(1).roleId(), 102, "출장");
        incidents.discharge(id, 101, LocalDate.now().plusDays(4));
        incidents.await(id);
        incidents.contribute(id, 102, "CARE_DAY", 2, null);
        incidents.requestSplit(id, 101, null);
        profiles.saveConsent(1, null, null, true);
        String before = plain(incidents.view(id));

        store.flush();                                   // 디스크(DB)에 씀
        forgetIncidents();                               // 서버가 꺼진 것처럼 메모리를 비움
        profiles.saveConsent(1, null, null, false);      // 메모리 값을 바꿔 둠
        incidents.restore();                             // 서버가 다시 켜질 때처럼 되살림
        profiles.restore();

        assertThat(plain(incidents.view(id))).isEqualTo(before);
        assertThat(profiles.consent(1).callSummary()).isTrue();
        // 되살린 사고는 이어서 쓸 수 있다: 결정 투표가 되고, 새 사고 번호가 겹치지 않는다
        var d = incidents.view(id).decisions().get(0);
        incidents.vote(id, d.decisionId(), 101, "B");
        assertThat(incidents.view(id).decisions().get(0).votes()).containsEntry(101L, "B");
        long next = incidents.open(2, 0, IncidentType.ISOLATION, "", null).incidentId();
        assertThat(next).isGreaterThan(id);
    }
}
