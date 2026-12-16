package com.meonjeobom.security;

/** 429: 너무 여러 번 시도함 */
public class TooMany extends RuntimeException {
    public TooMany(String m) { super(m); }
}
