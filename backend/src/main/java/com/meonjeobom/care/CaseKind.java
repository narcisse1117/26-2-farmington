package com.meonjeobom.care;

/** 확인 건이 생긴 이유 */
public enum CaseKind {
    NO_ANSWER("안부전화 무응답"),
    CONCERN("통화 중 이상 신호"),
    SOS("부모님 '도와주세요'"),
    ACCIDENT("통화 중 사고 징후");

    public final String label;

    CaseKind(String label) { this.label = label; }
}
