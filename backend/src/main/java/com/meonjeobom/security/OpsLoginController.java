package com.meonjeobom.security;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 대시보드 로그인: 관제 키를 한 번 넣으면 12시간 쿠키. 같은 주소에서 5번 틀리면 5분 막는다 */
@RestController
@RequiredArgsConstructor
public class OpsLoginController {
    private final OpsLock lock;
    private final Throttle throttle = new Throttle(5, 300);

    public record Login(String key) {}

    @PostMapping("/api/ops/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody(required = false) Login body, HttpServletRequest req) {
        if (!lock.locked()) return ResponseEntity.ok(Map.of("ok", true, "locked", false));
        String ip = clientIp(req);
        if (throttle.blocked(ip)) return ResponseEntity.status(429).body(Map.of("error", "여러 번 틀려서 5분 동안 막았어요"));
        if (body == null || !lock.matches(body.key())) {
            throttle.fail(ip);
            return ResponseEntity.status(401).body(Map.of("error", "관제 키가 맞지 않아요"));
        }
        throttle.clear(ip);
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, lock.loginCookie(secure(req)).toString()).body(Map.of("ok", true, "locked", true));
    }

    @PostMapping("/api/ops/logout")
    public ResponseEntity<Map<String, Object>> logout(HttpServletRequest req) {
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, OpsLock.logoutCookie(secure(req)).toString()).body(Map.of("ok", true));
    }

    public static boolean secure(HttpServletRequest req) {
        return req.isSecure() || "https".equalsIgnoreCase(req.getHeader("X-Forwarded-Proto"));
    }

    public static String clientIp(HttpServletRequest req) {
        String f = req.getHeader("X-Forwarded-For");
        return f != null && !f.isBlank() ? f.split(",")[0].trim() : req.getRemoteAddr();
    }
}
