package com.meonjeobom.care;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 판단 규칙: 가구 위험 점수. AI가 아니라 정해진 점수표로 계산해 누구에게나 설명할 수 있게 한다.
 *
 * <pre>
 * 특보 중 + 해당 날씨 취약       +2
 * 안부전화 무응답                +2
 * 다시 건 전화도 무응답          +3
 * 오늘 활동 신호 없음            +1  (받은 통화, 부모님 앱 버튼)
 * 특보 중 통화에서 걱정되는 말   +2
 * 7점 이상 위험 · 3점 이상 주의 · 그 아래 낮음
 * </pre>
 * 특보가 없으면 무응답이 두 번이어도 6점(주의)이라, 특보 날 취약 가구만 '위험'으로 올라간다.
 * 점수표는 시연용 초안이다. 팀에서 정하면 숫자만 바꾼다.
 */
public final class RiskRule {
    public static final int DANGER = 7;
    public static final int WATCH = 3;

    public record Risk(int score, String level, String label, List<String> reasons) {
        public boolean danger() { return "DANGER".equals(level); }
    }

    private RiskRule() {}

    public static Risk of(Household h, Weather w, LocalDate today) {
        int score = 0;
        List<String> why = new ArrayList<>();
        boolean focus = h.focus(w);
        if (focus) {
            score += 2;
            why.add(w.kind().label + "특보 · " + h.vulnerableLabel(w.kind()) + " +2");
        }
        if (h.missedCalls >= 1) {
            score += 2;
            why.add("안부전화 무응답 +2");
        }
        if (h.missedCalls >= 2) {
            score += 3;
            why.add("다시 건 전화도 무응답 +3");
        }
        if (!h.getCrisis().isEmpty()) {
            score += 2;
            why.add("위기정보 " + String.join("·", h.getCrisis()) + " +2");
        }
        if (h.lastActivity == null || h.lastActivity.toLocalDate().isBefore(today)) {
            score += 1;
            why.add("오늘 활동 신호 없음 +1");
        }
        if (focus && h.lastCall != null && h.lastCall.answered() && !h.lastCall.signals().isEmpty()
                && h.lastCall.at().toLocalDate().equals(today)) {
            score += 2;
            why.add("통화에서 걱정되는 말 +2");
        }
        if (score >= DANGER) return new Risk(score, "DANGER", "위험", why);
        if (score >= WATCH) return new Risk(score, "WATCH", "주의", why);
        return new Risk(score, "LOW", "낮음", why);
    }
}
