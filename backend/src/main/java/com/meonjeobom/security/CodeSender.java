package com.meonjeobom.security;

/** 인증 번호 보내기. 문자 업체가 정해지면 구현을 하나 더 붙인다. 없으면 보내지 않는다 (auth.show-code 일 때만 응답에 번호를 실어 개발·시연에 씀) */
public interface CodeSender {
    /** 보냈으면 true */
    boolean send(String phone, String code);

    /** 문자 업체가 없을 때 쓰는 기본값: 아무것도 보내지 않는다 */
    class None implements CodeSender {
        @Override public boolean send(String phone, String code) { return false; }
    }
}
