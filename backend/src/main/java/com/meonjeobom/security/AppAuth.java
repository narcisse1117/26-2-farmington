package com.meonjeobom.security;

import com.meonjeobom.incident.IncidentService;
import com.meonjeobom.incident.data.Profiles;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 앱 API 권한. 헤더 Authorization: Bearer <토큰> 으로 누구인지 알고, 그 가족 것만 쓰게 한다.
 * - /api/guardian/parents/{부모님}/** · /api/guardian/incidents/{사고}/** · /api/incidents/{사고}/** : 그 부모님의 자녀만
 * - /api/senior/{부모님}/** : 그 부모님 폰. 자녀는 읽기와 보험 등록만 (동의 바꾸기·도와주세요·말벗은 부모님만)
 * - /api/accounts/guardians/{자녀}/** : 그 자녀만
 * - 관제 키가 있으면 모두 통과 (대시보드 개발자 도구)
 * 토큰이 없을 때: auth.required=false 면 예전처럼 통과 (앱이 토큰을 보내기 전까지), true 면 401.
 * 토큰이 있는데 틀리거나 만료면 언제나 401.
 */
@Slf4j
@Component
@Order(2)
public class AppAuth extends OncePerRequestFilter {
    public static final String ATTR = "auth.identity";
    private static final Pattern PARENT = Pattern.compile("^/api/guardian/parents/(\\d+)(/.*)?$");
    private static final Pattern INCIDENT = Pattern.compile("^/api/(?:guardian/)?incidents/(\\d+)(/.*)?$");
    private static final Pattern SENIOR = Pattern.compile("^/api/senior/(\\d+)(/.*)?$");
    private static final Pattern GUARDIAN_ACC = Pattern.compile("^/api/accounts/guardians/(\\d+)(/.*)?$");

    private final Sessions sessions;
    private final OpsLock ops;
    private final ObjectProvider<Profiles> profiles;
    private final ObjectProvider<IncidentService> incidents;
    private final boolean required;

    public AppAuth(Sessions sessions, OpsLock ops, ObjectProvider<Profiles> profiles, ObjectProvider<IncidentService> incidents,
                   @Value("${auth.required:false}") boolean required) {
        this.sessions = sessions;
        this.ops = ops;
        this.profiles = profiles;
        this.incidents = incidents;
        this.required = required;
        if (!required) log.warn("AUTH_REQUIRED=false: 토큰 없는 앱 요청도 받아요. 앱이 토큰을 보내기 시작하면 true 로 바꾸세요");
    }

    public static Sessions.Identity identity(HttpServletRequest req) { return (Sessions.Identity) req.getAttribute(ATTR); }

    public boolean required() { return required; }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        String path = req.getRequestURI();
        String header = req.getHeader("Authorization");
        Sessions.Identity me = null;
        if (header != null && header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            me = sessions.find(header.substring(7).trim()).orElse(null);
            if (me == null) { fail(res, 401, "다시 로그인해 주세요"); return; }
            req.setAttribute(ATTR, me);
        }
        if (!appPath(path, req.getMethod()) || (ops.locked() && ops.allowed(req))) { chain.doFilter(req, res); return; }
        if (me == null) {
            if (required) { fail(res, 401, "로그인이 필요해요"); return; }
            chain.doFilter(req, res);
            return;
        }
        int code = check(me, path, req.getMethod());
        if (code != 200) { fail(res, code, code == 404 ? "없는 사고예요" : "이 가족의 정보가 아니에요"); return; }
        chain.doFilter(req, res);
    }

    /** 로그인해야 쓰는 앱 경로 */
    static boolean appPath(String path, String method) {
        return path.startsWith("/api/guardian/") || path.startsWith("/api/senior/") || path.startsWith("/api/incidents/")
                || path.startsWith("/api/accounts/guardians/") || (path.equals("/api/accounts/guardians") && "POST".equals(method));
    }

    int check(Sessions.Identity me, String path, String method) {
        Matcher m;
        if ((m = PARENT.matcher(path)).matches()) return family(me, Long.parseLong(m.group(1))) ? 200 : 403;
        if ((m = INCIDENT.matcher(path)).matches()) {
            Optional<Long> sid = incidents.getObject().seniorOf(Long.parseLong(m.group(1)));
            if (sid.isEmpty()) return me.kind() == Sessions.Kind.GUARDIAN ? 404 : 403;
            return family(me, sid.get()) ? 200 : 403;
        }
        if ((m = SENIOR.matcher(path)).matches()) {
            long sid = Long.parseLong(m.group(1));
            if (me.senior(sid)) return 200;
            String rest = m.group(2) == null ? "" : m.group(2);
            boolean guardianMay = "GET".equals(method) || rest.startsWith("/insurance");
            return guardianMay && family(me, sid) ? 200 : 403;
        }
        if ((m = GUARDIAN_ACC.matcher(path)).matches()) return me.guardian(Long.parseLong(m.group(1))) ? 200 : 403;
        if (path.equals("/api/accounts/guardians")) return me.kind() == Sessions.Kind.SENIOR ? 403 : 200; // 번호 비교는 컨트롤러에서
        return me.kind() == Sessions.Kind.SENIOR ? 403 : 200; // 그 밖의 /api/guardian/** (예전 확인 건 등): 자녀만, 본문 guardianId 는 따로 검사
    }

    boolean family(Sessions.Identity me, long seniorId) {
        if (me.kind() != Sessions.Kind.GUARDIAN) return false;
        try {
            return profiles.getObject().family(seniorId).stream().anyMatch(g -> g.id() == me.guardianId());
        } catch (RuntimeException e) {
            return false; // 없는 부모님
        }
    }

    static void fail(HttpServletResponse res, int status, String msg) throws IOException {
        res.setStatus(status);
        res.setContentType("application/json;charset=UTF-8");
        res.getWriter().write("{\"error\":\"" + msg + "\"}");
    }
}
