package com.meonjeobom.care;

import java.util.List;
import java.util.Optional;

/**
 * 사고 징후 규칙. 통화 내용에 이 말이 있으면 AI 판단을 기다리지 않고 119 요청을 먼저 낸다.
 * (CLAUDE.md '꼭 지킬 시스템 규칙')
 */
public final class AccidentRule {
    /** 자녀 앱 통화 기록의 위급 표시(CheckAgent)도 이 목록을 쓴다 */
    public static final List<String> WORDS = List.of(
            "넘어졌", "넘어져", "쓰러졌", "쓰러져", "못 일어나", "일어날 수가 없",
            "숨이 안", "숨이 차", "숨을 못", "숨쉬기 힘들", "가슴이 아파", "가슴이 답답",
            "피가 나", "불이 났", "연기가", "살려");

    private AccidentRule() {}

    /** 걸린 말을 돌려준다. 없으면 empty */
    public static Optional<String> match(String text) {
        if (text == null) return Optional.empty();
        String t = text.replace(" ", "");
        return WORDS.stream().filter(w -> t.contains(w.replace(" ", ""))).findFirst();
    }
}
