package com.meonjeobom.care;

/** 잘못된 요청 (없는 가구, 이미 끝난 건, 순서가 맞지 않는 버튼 등) → 400 */
public class CareException extends RuntimeException {
    public CareException(String message) { super(message); }
}
