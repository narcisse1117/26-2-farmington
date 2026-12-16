package com.meonjeobom.security;

/** 403: 로그인은 했지만 그 가족·그 사람의 것이 아님 */
public class Forbidden extends RuntimeException {
    public Forbidden(String m) { super(m); }
}
