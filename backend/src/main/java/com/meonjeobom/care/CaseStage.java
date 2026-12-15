package com.meonjeobom.care;

/** 확인 건 진행 단계. 앱 흐름(가족 → 당번 수락 → 도착 → 결과) 순서 그대로. */
public enum CaseStage {
    FAMILY("가족 확인 중"),
    HELPER_REQUESTED("당번 요청"),
    HELPER_ACCEPTED("당번 가는 중"),
    HELPER_ARRIVED("당번 도착"),
    EMERGENCY("119 연락"),
    CLOSED("확인 끝");

    public final String label;

    CaseStage(String label) { this.label = label; }
}
