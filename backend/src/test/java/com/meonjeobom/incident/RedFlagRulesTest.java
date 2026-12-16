package com.meonjeobom.incident;

import com.meonjeobom.incident.calc.RedFlagRules;
import com.meonjeobom.incident.calc.RedFlagRules.Level;
import com.meonjeobom.incident.calc.RedFlagRules.Sign;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** 안부전화에서 들은 부모님 말 → 위험 신호. 판정은 코드 규칙만 한다 (AI는 증상 낱말을 근거와 함께 보태기만) */
class RedFlagRulesTest {

    @Test
    void 어지럼_구토_뒷목은_뇌출혈_전조_신호로_응급() {
        var r = RedFlagRules.judge("머리가 어지럽고, 아침엔 토했어. 뒷목이 너무 뻐근하네.");
        assertThat(r.level()).isEqualTo(Level.EMERGENCY);
        assertThat(r.pattern()).isEqualTo("BRAIN_BLEED");
        assertThat(r.title()).isEqualTo("뇌출혈 전조일 수 있는 신호");
        assertThat(r.signs()).extracting(Sign::code).containsExactly("DIZZY", "VOMIT", "NECK");
        assertThat(r.signs()).extracting(Sign::label).containsExactly("어지러움", "구토", "뒷목 뻐근함");
        assertThat(r.signs()).extracting(Sign::quote).containsExactly("어지럽", "토했", "뒷목이 너무 뻐근");
        assertThat(r.action()).contains("응급실").contains("119");
        assertThat(r.note()).isEqualTo("진단이 아니라 경고예요");
    }

    @Test
    void 말_어눌함이나_한쪽_마비는_뇌졸중_의심으로_응급() {
        assertThat(RedFlagRules.judge("오늘은 말이 좀 어눌하게 나와").pattern()).isEqualTo("STROKE");
        assertThat(RedFlagRules.judge("왼쪽 팔에 힘이 없어").level()).isEqualTo(Level.EMERGENCY);
        assertThat(RedFlagRules.judge("입이 한쪽으로 돌아간 것 같아").pattern()).isEqualTo("STROKE");
    }

    @Test
    void 가슴_통증에_식은땀이나_숨참이_더해지면_심장_응급() {
        var r = RedFlagRules.judge("가슴이 쥐어짜듯 아프고 식은땀이 나");
        assertThat(r.level()).isEqualTo(Level.EMERGENCY);
        assertThat(r.pattern()).isEqualTo("HEART");
        assertThat(RedFlagRules.judge("가슴이 좀 답답해").level()).isEqualTo(Level.URGENT);
    }

    @Test
    void 두_가지만_겹치면_오늘_진료_권함() {
        var r = RedFlagRules.judge("머리가 아프고 속이 울렁거려");
        assertThat(r.level()).isEqualTo(Level.URGENT);
        assertThat(r.pattern()).isEqualTo("BRAIN_BLEED");
    }

    @Test
    void 하나만_있으면_가족에게_살펴볼_점() {
        var r = RedFlagRules.judge("아침에 좀 어지러웠어");
        assertThat(r.level()).isEqualTo(Level.WATCH);
        assertThat(r.signs()).extracting(Sign::code).containsExactly("DIZZY");
    }

    @Test
    void 아니라고_한_말은_세지_않는다() {
        assertThat(RedFlagRules.judge("어지럽진 않아. 토하지도 않았고.").level()).isEqualTo(Level.NONE);
        assertThat(RedFlagRules.judge("안 토했어, 괜찮아").level()).isEqualTo(Level.NONE);
        assertThat(RedFlagRules.judge("밥 잘 먹었어. 오늘 날씨 좋네").level()).isEqualTo(Level.NONE);
        assertThat(RedFlagRules.judge(null).level()).isEqualTo(Level.NONE);
    }

    @Test
    void AI가_근거와_함께_보탠_증상은_말에_있을_때만_받는다() {
        String said = "골이 띵하고 아침에 게웠어. 목덜미가 땡겨";
        // 낱말 규칙만으로는 '골이 띵', '게웠' 을 못 잡을 수 있다 → AI가 근거 문장과 함께 보탠다
        var extra = java.util.List.of(
                new Sign("HEADACHE", "두통", "골이 띵하고"),
                new Sign("VOMIT", "구토", "게웠어"),
                new Sign("CHEST", "가슴 통증", "가슴이 찢어질 듯"),   // 말에 없는 근거 → 버림
                new Sign("FOO", "없는 증상", "목덜미"));              // 목록에 없는 코드 → 버림
        var r = RedFlagRules.judge(said, extra);
        assertThat(r.signs()).extracting(Sign::code).containsExactlyInAnyOrder("HEADACHE", "VOMIT", "NECK");
        assertThat(r.level()).isEqualTo(Level.EMERGENCY);
        assertThat(r.aiSigns()).isEqualTo(Set.of("HEADACHE", "VOMIT"));
    }
}
