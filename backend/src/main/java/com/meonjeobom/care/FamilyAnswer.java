package com.meonjeobom.care;

/** 자녀 앱 무응답 화면의 가족 응답 현황 */
public enum FamilyAnswer {
    NOTIFIED("알림 받음"),
    TRYING("직접 거는 중"),
    REACHED("통화 완료"),
    NOT_REACHED("걸었지만 안 받으심"),
    CANT("지금 못 해요"),
    OUTING("외출·외박 중이라고 알림");

    public final String label;

    FamilyAnswer(String label) { this.label = label; }

    /** 이 자녀 차례가 끝났는지 (못 하거나 안 됨) */
    boolean gaveUp() { return this == NOT_REACHED || this == CANT; }
}
