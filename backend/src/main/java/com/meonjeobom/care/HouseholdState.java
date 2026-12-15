package com.meonjeobom.care;

/** 가구 상태. 라벨은 자녀 앱 '오늘 상태 카드'와 같은 말을 쓴다. */
public enum HouseholdState {
    WAITING("오늘 전화 전"),
    NORMAL("평소와 같음"),
    OUTING("외출·외박"),
    CONCERN("살펴볼 점"),
    NEED_CHECK("확인 필요"),
    EMERGENCY("119 연락");

    public final String label;

    HouseholdState(String label) { this.label = label; }
}
