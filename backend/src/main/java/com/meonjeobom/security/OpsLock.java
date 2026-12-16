package com.meonjeobom.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;

/**
 * 관제 잠금. OPS_KEY 가 있으면 관제 API는 헤더 X-Ops-Key 나 로그인 쿠키(ops)가 있어야 쓴다.
 * 잠그는 곳: /api/ops/** (사고 전체 목록·초기화·시연 재생·키 상태), /api/calls/** (가짜 통화 결과), /api/helper/** (옛 당번), 당번 가입.
 * 쿠키에는 키가 아니라 키의 해시가 들어간다. OPS_KEY 가 비어 있으면 잠그지 않는다 (개발용, 서버 로그에 경고).
 */
@Slf4j
@Component
@Order(1)
public class OpsLock extends OncePerRequestFilter {
    public static final String COOKIE = "ops";
    private final String key;

    public OpsLock(@Value("${ops.key:}") String key) {
        this.key = key == null ? "" : key.trim();
        if (this.key.isEmpty()) log.warn("OPS_KEY 가 비어 있어 관제 API가 잠겨 있지 않아요. 실제 서버에서는 .env 에 OPS_KEY 를 넣으세요");
    }

    public boolean locked() { return !key.isEmpty(); }

    public boolean matches(String given) {
        return given != null && locked() && same(given, key);
    }

    String token() { return sha256("함께이음-ops:" + key); }

    public ResponseCookie loginCookie(boolean secure) {
        return ResponseCookie.from(COOKIE, token()).httpOnly(true).secure(secure).sameSite("Strict").path("/").maxAge(Duration.ofHours(12)).build();
    }

    public static ResponseCookie logoutCookie(boolean secure) {
        return ResponseCookie.from(COOKIE, "").httpOnly(true).secure(secure).sameSite("Strict").path("/").maxAge(0).build();
    }

    static boolean guarded(String path, String method) {
        if (path.equals("/api/ops/login") || path.equals("/api/ops/logout")) return false;
        return path.startsWith("/api/ops/") || path.startsWith("/api/calls/") || path.startsWith("/api/helper/")
                || (path.equals("/api/accounts/helpers") && "POST".equals(method));
    }

    public boolean allowed(HttpServletRequest req) {
        if (!locked()) return true;
        if (matches(req.getHeader("X-Ops-Key"))) return true;
        if (req.getCookies() != null) for (Cookie c : req.getCookies())
            if (COOKIE.equals(c.getName()) && same(c.getValue(), token())) return true;
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        if (guarded(req.getRequestURI(), req.getMethod()) && !allowed(req)) {
            res.setStatus(401);
            res.setContentType("application/json;charset=UTF-8");
            res.getWriter().write("{\"error\":\"관제 키가 필요해요\"}");
            return;
        }
        chain.doFilter(req, res);
    }

    static boolean same(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    static String sha256(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
}
