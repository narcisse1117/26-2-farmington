package com.meonjeobom.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** 모든 응답에 기본 보안 헤더. API 응답은 캐시하지 않는다 (개인정보가 프록시·브라우저에 남지 않게) */
@Component
@Order(0)
public class SecurityHeaders extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        res.setHeader("X-Content-Type-Options", "nosniff");
        res.setHeader("X-Frame-Options", "DENY");
        res.setHeader("Referrer-Policy", "no-referrer");
        res.setHeader("Permissions-Policy", "camera=(), microphone=(), geolocation=()");
        String uri = req.getRequestURI();
        if (uri.startsWith("/api/")) res.setHeader("Cache-Control", "no-store");
        // 대시보드 화면은 배포하면 바로 새 것으로 (브라우저가 예전 화면을 붙잡고 있지 않게)
        else if (uri.equals("/") || uri.endsWith(".html")) res.setHeader("Cache-Control", "no-cache");
        if (OpsLoginController.secure(req)) res.setHeader("Strict-Transport-Security", "max-age=31536000");
        chain.doFilter(req, res);
    }
}
