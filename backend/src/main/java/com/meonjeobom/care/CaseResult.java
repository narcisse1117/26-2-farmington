package com.meonjeobom.care;

/** 확인 건이 어떻게 끝났는지 */
public enum CaseResult {
    PARENT_OK("부모님이 '괜찮아요'"),
    PARENT_OUTING("부모님이 '외출해요'"),
    FAMILY_REACHED("가족과 통화 완료"),
    FAMILY_OUTING("가족이 외출·외박 확인"),
    HELPER_OK("당번 확인: 괜찮으세요"),
    HELPER_ABSENT("당번 확인: 안 계세요"),
    NEED_HELP("도움 필요 (119)"),
    CALL_OK("다시 건 안부전화 정상"),
    OPS_CLOSED("관제에서 마감");

    public final String label;

    CaseResult(String label) { this.label = label; }
}
