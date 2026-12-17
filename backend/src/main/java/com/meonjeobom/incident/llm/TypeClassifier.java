package com.meonjeobom.incident.llm;

import com.meonjeobom.incident.Model.IncidentType;
import org.springframework.stereotype.Component;

/**
 * 자녀가 쓴 메모 → 사고 종류. 입구 버튼이 있으면 버튼이 우선이고, 메모만 있을 때 쓴다.
 * 키워드 규칙을 먼저 쓰고, 규칙으로 못 고르면 Gemini 에 묻는다 (키가 없으면 급성통증으로 본다: 응급실부터 찾는 쪽이 안전).
 */
@Component
public class TypeClassifier {
    private final Explainer llm;

    public TypeClassifier(Explainer llm) { this.llm = llm; }

    /** how: 어떻게 정했는지 (종합 에이전트 화면에 보인다) */
    public record Result(IncidentType type, String how) {}

    public IncidentType classify(String note) { return explain(note).type(); }

    public Result explain(String note) {
        IncidentType byRule = byKeyword(note);
        if (byRule != null) return new Result(byRule, "낱말 규칙으로");
        if (note != null && !note.isBlank()) {
            String answer = llm.ask("다음 메모는 어르신에게 생긴 일이다. FRACTURE(넘어짐·골절·다침), ACUTE(갑자기 많이 아픔), MISSING(어디 계신지 모름), "
                    + "COGNITIVE(기억·행동 이상), ISOLATION(오래 연락 안 됨) 중 하나만 영어 단어로 답하라.\n메모: " + note);
            if (answer != null) for (IncidentType t : IncidentType.values()) if (answer.toUpperCase().contains(t.name())) return new Result(t, "AI(Gemini)가");
        }
        return new Result(IncidentType.ACUTE, "판단할 낱말이 없어 기본값으로");
    }

    static IncidentType byKeyword(String note) {
        if (note == null) return null;
        String n = note.replace(" ", "");
        if (has(n, "넘어", "골절", "부러", "미끄러", "낙상", "다치", "다쳤")) return IncidentType.FRACTURE;
        if (has(n, "실종", "어디계신지", "안계세요", "안계셔", "집에없", "길을잃", "사라")) return IncidentType.MISSING;
        if (has(n, "가슴", "흉통", "어눌", "쓰러", "마비", "숨이", "의식", "뇌졸중", "심근경색", "통증", "어지럽", "어지러", "토했", "구토", "뒷목", "두통")) return IncidentType.ACUTE;
        if (has(n, "기억", "치매", "같은말", "반복", "못알아", "헷갈", "몰라보", "밀치", "욕설", "욕을", "괴물", "헛것", "환각", "섬망", "엉뚱한", "난폭", "때리")) return IncidentType.COGNITIVE;
        if (has(n, "연락이안", "전화를안", "안받", "우울", "외로")) return IncidentType.ISOLATION;
        return null;
    }

    private static boolean has(String s, String... keys) { for (String k : keys) if (s.contains(k)) return true; return false; }
}
