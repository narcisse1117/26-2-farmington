package com.meonjeobom.ops;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/** 관제 대시보드(static/index.html)의 지도 고침이 빠지지 않았는지 본다. 화면 자체는 브라우저로 확인함 */
class DashboardPageTest {

    static String page() throws IOException {
        try (InputStream in = DashboardPageTest.class.getResourceAsStream("/static/index.html")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void 사고_카드와_지도가_이어진다() throws IOException {
        String p = page();
        assertThat(p).contains("data-focusinc=\"${i.incidentId}\"");   // 사고 카드의 '지도에서 보기'
        assertThat(p).contains("function focusIncident(");              // 사고의 첫 칸(응급실)을 지도에 그림
        assertThat(p).contains("MAP.update(S, INC)");                    // 새 사고가 열리면 지도가 따라감
        assertThat(p).contains("사고 화면과 같은 목록");
    }

    @Test
    void 퇴원_뒤_재활_기관을_사고_카드와_지도에_보여준다() throws IOException {
        String p = page();
        assertThat(p).contains("function rehabView(i)").contains("${rehabView(i)}");
        assertThat(p).contains("inc.rehab?.places");
        // 사고 직후엔 응급실, 퇴원 뒤엔 재활 기관만 (같이 그리지 않음)
        assertThat(p).contains("function focusIncident(id, manual, phase)").contains("data-mphase=\"rehab\"");
    }

    @Test
    void 에이전트_생각_흐름을_실시간으로_보여준다() throws IOException {
        String p = page();
        assertThat(p).contains("function traceView(i)").contains("${traceView(i)}").contains("에이전트 생각 흐름");
    }

    @Test
    void 영어_지명_대신_한국어_구동_이름() throws IOException {
        String p = page();
        assertThat(p).doesNotContain("World_Dark_Gray_Reference");
        assertThat(p).contains("function drawNames(");
    }

    @Test
    void 층수_노후_버튼이_체크_상태를_되돌리지_않는다() throws IOException {
        String p = page();
        assertThat(p).contains("${wanted(L) ? 'checked' : ''}");
        assertThat(p).contains("bldMode = m.dataset.bmode; drawBld();");
    }

    @Test
    void 개발자_도구는_접혀_있다() throws IOException {
        String p = page();
        assertThat(p).contains("<details id=\"dev\" ${devOpen ? 'open' : ''}>");
        assertThat(p).contains("devOpen = false");
    }
}
