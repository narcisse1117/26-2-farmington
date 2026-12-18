package com.meonjeobom.incident;

import com.meonjeobom.agent.CheckAgent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

import static org.assertj.core.api.Assertions.assertThat;

/** 시연 통화(관제 '부모님 말 넣기'·시연 재생의 통화 단계)도 자녀 앱 통화 기록에 남아야 'AI 안부전화 알림'으로 열린 사고와 이어진다 */
@SpringBootTest(properties = {"care.auto-call=false", "demo.mode=true"})
@DirtiesContext
class DemoCallRecordTest {
    @Autowired IncidentService incidents;
    @Autowired CallWatchAgent watch;
    @Autowired CheckAgent calls;

    @BeforeEach
    void clean() { incidents.reset(); }

    @Test
    void 시연_통화가_통화_기록에_남는다() {
        int before = calls.recent(1).size();
        watch.hearDemoCall(1, "머리가 깨질 듯이 아프고 아까 토했어");
        var list = calls.recent(1);
        assertThat(list).hasSize(before + 1);
        var c = list.get(0);
        assertThat(c.status()).isEqualTo("completed");
        assertThat(c.done()).isTrue();
        assertThat(c.transcript()).anyMatch(l -> l.who().equals("부모님") && l.text().contains("머리가 깨질"));
        assertThat(c.summary()).contains("위험 신호");
        assertThat(c.followUps()).isNotEmpty();
    }
}
