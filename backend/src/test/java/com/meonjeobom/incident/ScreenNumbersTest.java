package com.meonjeobom.incident;

import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.Model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** 화면끼리 숫자가 어긋나지 않게: 진행 기록의 숫자가 신청서 화면·비용 화면과 같아야 한다 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class ScreenNumbersTest {
    @Autowired IncidentService incidents;

    @BeforeEach
    void clean() { incidents.reset(); }

    @Test
    void 퇴원_날짜로_신청서가_늘면_행정이_모두_몇_개인지_다시_알린다() {
        long id = incidents.open(1, 101, IncidentType.ACUTE, "머리가 아프다고 하세요", null).incidentId();
        incidents.await(id);
        incidents.chooseFirst(id, 101, incidents.view(id).first().items().get(0).name());
        incidents.await(id);
        int before = incidents.forms(id).size();
        incidents.discharge(id, 101, LocalDate.now().plusDays(5));
        incidents.await(id);
        int after = incidents.forms(id).size();
        assertThat(after).isGreaterThan(before);
        IncidentView v = incidents.view(id);
        assertThat(v.timeline()).anyMatch(t -> t.who().equals("ADMIN") && t.text().contains("신청서 초안 " + (after - before) + "개를 더") && t.text().contains("모두 " + after + "개"));
    }

    @Test
    void 지원금이_없으면_비용_줄에_지원_0만원을_쓰지_않는다() {
        long id = incidents.open(1, 101, IncidentType.ACUTE, "머리가 아프다고 하세요", null).incidentId();
        incidents.await(id);
        incidents.chooseFirst(id, 101, incidents.view(id).first().items().get(0).name());
        incidents.await(id);
        IncidentView v = incidents.view(id);
        assertThat(v.money().facts().supportTotal()).isZero();
        assertThat(v.timeline()).filteredOn(t -> t.who().equals("COST")).noneMatch(t -> t.text().contains("지원 0"));
    }
}
