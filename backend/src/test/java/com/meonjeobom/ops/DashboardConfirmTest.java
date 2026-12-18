package com.meonjeobom.ops;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** 관제 대시보드: 시연 중 잘못 누르면 두 폰의 사고가 사라지는 버튼(재생·초기화)은 확인을 받는다 */
class DashboardConfirmTest {
    @Test
    void 재생과_사고_초기화_버튼은_확인을_받는다() throws Exception {
        String html;
        try (var in = getClass().getResourceAsStream("/static/index.html")) { html = new String(in.readAllBytes(), StandardCharsets.UTF_8); }
        var m = Pattern.compile("<button[^>]*data-p=\"(/api/ops/demo/replay[^\"]*|/api/ops/incidents/reset)\"[^>]*>").matcher(html);
        int n = 0;
        while (m.find()) { n++; assertThat(m.group()).as(m.group(1)).contains("data-confirm="); }
        assertThat(n).isGreaterThanOrEqualTo(7);
    }
}
