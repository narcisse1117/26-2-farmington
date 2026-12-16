package com.meonjeobom.medication;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** 치료·회복: 등록한 약으로 복약표를 만들고, 식약처 DUR(노인주의·병용금기)과 대조한다 */
class MedicationTest {
    final ObjectMapper json = new ObjectMapper();

    @Test
    void 약_이름에서_먹는_때를_읽어_복약표를_만든다() {
        var s = Medications.schedule(List.of("아모디핀 5mg 아침", "메트포르민 500mg 아침·저녁", "졸피뎀 10mg 자기 전", "비타민D", "타이레놀 하루 세 번"));
        assertThat(s.get("아침")).containsExactly("아모디핀 5mg", "메트포르민 500mg", "타이레놀");
        assertThat(s.get("저녁")).containsExactly("메트포르민 500mg", "타이레놀");
        assertThat(s.get("자기 전")).containsExactly("졸피뎀 10mg");
        assertThat(s.get("점심")).containsExactly("타이레놀");
        assertThat(s.get("시간 미정")).containsExactly("비타민D");
    }

    @Test
    void 노인주의_성분은_내려받아_둔_목록으로_찾는다() {
        Medications m = new Medications(json, Optional.empty());
        var r = m.check(List.of("졸피뎀 10mg 자기 전", "이부프로펜 200mg", "아모디핀 5mg 아침"));
        assertThat(r.elderly()).extracting(Medications.Caution::ingredient).contains("졸피뎀", "이부프로펜").doesNotContain("아모디핀");
        assertThat(r.elderly()).allSatisfy(c -> assertThat(c.why()).isNotBlank());
        assertThat(r.live()).isFalse();
        assertThat(r.source()).contains("식품의약품안전처");
    }

    @Test
    void 병용금기는_식약처_API로_다른_약과_짝을_찾는다() {
        DurApi fake = new DurApi() {
            public List<Pair> taboo(String item) {
                if (item.equals("와파린")) return List.of(new Pair("와파린", "아스피린", "출혈 위험 증가"), new Pair("와파린", "메트로니다졸", "작용 증강"));
                return List.of();
            }
            public List<String> elderly(String item) { return List.of(); }
        };
        Medications m = new Medications(json, Optional.of(fake));
        var r = m.check(List.of("와파린 2mg 저녁", "아스피린 100mg 아침"));
        assertThat(r.pairs()).hasSize(1);
        assertThat(r.pairs().get(0).a()).isEqualTo("와파린 2mg");
        assertThat(r.pairs().get(0).b()).isEqualTo("아스피린 100mg");
        assertThat(r.pairs().get(0).why()).contains("출혈");
        assertThat(r.live()).isTrue();
    }
}
