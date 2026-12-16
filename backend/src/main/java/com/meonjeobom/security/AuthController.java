package com.meonjeobom.security;

import com.meonjeobom.account.AccountService;
import com.meonjeobom.account.Views;
import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.data.Profiles;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 휴대폰 로그인.
 * 1) POST /api/auth/code {phone} → 6자리 문자 (문자 업체가 없고 auth.show-code=true 면 응답 devCode 로)
 * 2) POST /api/auth/verify {phone, code} → token. 이미 가입한 자녀면 GUARDIAN, 아니면 PHONE (가입하면 GUARDIAN 이 됨)
 * 시연(demo.login=true): 010-0000-0101~0103 은 시연 가구 자녀 101~103, 010-0000-0001 은 시연 부모님. 인증 번호는 000000.
 */
@Slf4j
@RestController
@RequestMapping("/api/auth")
public class AuthController {
    static final String DEMO_CODE = "000000";
    private final PhoneCodes codes;
    private final Sessions sessions;
    private final CodeSender sender;
    private final AccountService accounts;
    private final Profiles profiles;
    private final boolean showCode, demoLogin;
    private final Throttle perPhone = new Throttle(5, 3600);   // 한 번호에 한 시간 5통
    private final Throttle perIp = new Throttle(30, 3600);     // 한 주소에서 한 시간 30통

    public AuthController(PhoneCodes codes, Sessions sessions, java.util.Optional<CodeSender> sender, AccountService accounts, Profiles profiles,
                          @Value("${auth.show-code:false}") boolean showCode, @Value("${demo.login:false}") boolean demoLogin) {
        this.codes = codes;
        this.sessions = sessions;
        this.sender = sender.orElseGet(CodeSender.None::new);
        this.accounts = accounts;
        this.profiles = profiles;
        this.showCode = showCode;
        this.demoLogin = demoLogin;
    }

    public record CodeRequest(String phone) {}

    public record VerifyRequest(String phone, String code) {}

    @PostMapping("/code")
    public Map<String, Object> code(@RequestBody CodeRequest req, HttpServletRequest http) {
        String phone = phone(req.phone());
        if (demoLogin && demo(phone) != null) return Map.of("sent", false, "expiresIn", 300, "demo", true);
        String ip = OpsLoginController.clientIp(http);
        if (perPhone.blocked(phone) || perIp.blocked(ip)) throw new TooMany("인증 번호를 너무 자주 받았어요. 잠시 뒤에 다시 해 주세요");
        perPhone.fail(phone);
        perIp.fail(ip);
        String code = codes.issue(phone);
        boolean sent = sender.send(phone, code);
        if (!sent && !showCode) log.warn("인증 번호를 보낼 문자 업체가 없어요 (auth.show-code=false 라 번호를 알려 주지도 않음)");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sent", sent);
        out.put("expiresIn", PhoneCodes.TTL.toSeconds());
        if (showCode) out.put("devCode", code);
        return out;
    }

    @PostMapping("/verify")
    public ResponseEntity<Map<String, Object>> verify(@RequestBody VerifyRequest req) {
        String phone = phone(req.phone());
        Demo d = demoLogin ? demo(phone) : null;
        if (d != null) {
            if (!DEMO_CODE.equals(req.code())) return ResponseEntity.status(401).body(Map.of("error", "인증 번호가 맞지 않아요"));
            return ResponseEntity.ok(login(d.kind(), d.id(), phone));
        }
        return switch (codes.check(phone, req.code())) {
            case OK -> {
                java.util.Optional<Long> gid = accounts.guardianIdByPhone(phone);
                yield ResponseEntity.ok(gid.isPresent() ? login(Sessions.Kind.GUARDIAN, gid.get(), phone) : login(Sessions.Kind.PHONE, null, phone));
            }
            case WRONG -> ResponseEntity.status(401).body(Map.of("error", "인증 번호가 맞지 않아요"));
            case LOCKED -> ResponseEntity.status(429).body(Map.of("error", "여러 번 틀렸어요. 인증 번호를 새로 받아 주세요"));
            case NONE -> ResponseEntity.status(401).body(Map.of("error", "인증 번호가 없거나 시간이 지났어요. 새로 받아 주세요"));
        };
    }

    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> me(HttpServletRequest http) {
        Sessions.Identity me = AppAuth.identity(http);
        if (me == null) return ResponseEntity.status(401).body(Map.of("error", "로그인이 필요해요"));
        return ResponseEntity.ok(describe(me.kind(), me.kind() == Sessions.Kind.GUARDIAN ? me.guardianId() : me.seniorId(), me.phone()));
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(HttpServletRequest http) {
        Sessions.Identity me = AppAuth.identity(http);
        if (me != null) sessions.delete(me.tokenHash());
        return Map.of("ok", true);
    }

    Map<String, Object> login(Sessions.Kind kind, Long id, String phone) {
        Map<String, Object> out = describe(kind, id, phone);
        out.put("token", sessions.create(kind, id, phone));
        return out;
    }

    Map<String, Object> describe(Sessions.Kind kind, Long id, String phone) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kind", kind.name());
        out.put("guardianId", kind == Sessions.Kind.GUARDIAN ? id : null);
        out.put("seniorId", kind == Sessions.Kind.SENIOR ? id : null);
        if (kind == Sessions.Kind.GUARDIAN) out.put("parents", parentsOf(id));
        if (kind == Sessions.Kind.SENIOR) out.put("name", profiles.senior(id).name());
        if (kind == Sessions.Kind.PHONE) out.put("phone", phone);
        return out;
    }

    /** 자녀가 연결된 부모님 (가입한 가족 + 시연 가구) */
    List<Map<String, Object>> parentsOf(long guardianId) {
        List<Map<String, Object>> out = new java.util.ArrayList<>();
        try {
            for (Views.Parent p : accounts.guardian(guardianId).parents()) out.add(Map.of("seniorId", p.seniorId(), "name", p.name()));
        } catch (CareException e) { /* 시연 가구 자녀는 DB 계정이 없다 */ }
        long demo = profiles.demoSeniorId();
        if (out.stream().noneMatch(m -> ((Number) m.get("seniorId")).longValue() == demo)
                && profiles.family(demo).stream().anyMatch(g -> g.id() == guardianId))
            out.add(Map.of("seniorId", demo, "name", profiles.senior(demo).name()));
        return out;
    }

    record Demo(Sessions.Kind kind, long id) {}

    Demo demo(String phone) {
        if (phone.equals("01000000001")) return new Demo(Sessions.Kind.SENIOR, profiles.demoSeniorId());
        if (phone.matches("0100000010\\d")) {
            long gid = Long.parseLong(phone.substring(8));
            if (profiles.family(profiles.demoSeniorId()).stream().anyMatch(g -> g.id() == gid)) return new Demo(Sessions.Kind.GUARDIAN, gid);
        }
        return null;
    }

    static String phone(String raw) {
        String p = raw == null ? "" : raw.replaceAll("\\D", "");
        if (!p.matches("01\\d{8,9}")) throw new CareException("휴대폰 번호를 확인해 주세요 (예: 010-1234-5678)");
        return p;
    }
}
