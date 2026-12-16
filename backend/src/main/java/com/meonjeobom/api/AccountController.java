package com.meonjeobom.api;

import com.meonjeobom.account.AccountService;
import com.meonjeobom.account.Views;
import com.meonjeobom.care.CareException;
import com.meonjeobom.security.AppAuth;
import com.meonjeobom.security.Forbidden;
import com.meonjeobom.security.Sessions;
import com.meonjeobom.security.Throttle;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 가족 연결 (가입·부모님 등록·연결 번호·형제 초대·당번 가입). 가입은 휴대폰 인증(/api/auth)을 한 토큰으로, 그 번호로만 */
@RestController
@RequestMapping("/api/accounts")
@RequiredArgsConstructor
public class AccountController {
    private final AccountService accounts;
    private final Sessions sessions;
    private final com.meonjeobom.security.Erasure erasure;
    private final Throttle linkTries = new Throttle(10, 600); // 연결 번호: 같은 주소에서 10분에 10번까지

    /** 자녀 가입 겸 로그인 (같은 번호면 기존 계정과 등록한 부모님 목록). 토큰이 있으면 인증한 번호로만 가입되고, 토큰이 자녀 토큰이 된다 */
    @PostMapping("/guardians")
    public Views.Guardian signup(@RequestBody SignupRequest req, HttpServletRequest http) {
        Sessions.Identity me = AppAuth.identity(http);
        if (me != null && !samePhone(me.phone(), req.phone())) throw new Forbidden("인증한 번호로만 가입할 수 있어요");
        Views.Guardian g = accounts.signupGuardian(req.name(), req.phone());
        if (me != null && me.kind() != Sessions.Kind.GUARDIAN) sessions.becomeGuardian(me.tokenHash(), g.guardianId());
        return g;
    }

    /** 부모님 등록 해제: 그 부모님의 사고·동의·건강·보험·통화 기록을 모두 지운다 */
    @DeleteMapping("/guardians/{guardianId}/parents/{seniorId}")
    public java.util.Map<String, Object> removeParent(@PathVariable long guardianId, @PathVariable long seniorId) {
        erasure.removeParent(guardianId, seniorId);
        return java.util.Map.of("deleted", true);
    }

    /** 탈퇴: 계정·토큰·기기를 지우고, 혼자 돌보던 부모님 데이터도 지운다 (형제가 있으면 연결만 끊음) */
    @DeleteMapping("/guardians/{guardianId}")
    public java.util.Map<String, Object> deleteGuardian(@PathVariable long guardianId) {
        erasure.deleteGuardian(guardianId);
        return java.util.Map.of("deleted", true);
    }

    /** 부모님 폰을 바꿨을 때 새 연결 번호 (예전 폰 연결은 그대로 두고, 새 폰이 이 번호로 연결) */
    @PostMapping("/guardians/{guardianId}/parents/{seniorId}/link-code")
    public Views.Parent newLinkCode(@PathVariable long guardianId, @PathVariable long seniorId) {
        return accounts.newLinkCode(guardianId, seniorId);
    }

    static boolean samePhone(String a, String b) {
        return a != null && b != null && a.replaceAll("\\D", "").equals(b.replaceAll("\\D", ""));
    }

    @GetMapping("/guardians/{guardianId}")
    public Views.Guardian guardian(@PathVariable long guardianId) { return accounts.guardian(guardianId); }

    /** 부모님 등록 → 연결 번호 네 자리 + 형제 초대 번호 */
    @PostMapping("/guardians/{guardianId}/parents")
    public Views.Parent registerParent(@PathVariable long guardianId, @RequestBody Views.ParentRequest req) {
        return accounts.registerParent(guardianId, req);
    }

    /** 형제: 초대 번호로 같은 부모님에 참여 */
    @PostMapping("/guardians/{guardianId}/join")
    public Views.Parent join(@PathVariable long guardianId, @RequestBody JoinRequest req) {
        return accounts.joinFamily(guardianId, req.inviteCode(), req.relation());
    }

    /** 부모님 앱: 연결 번호 네 자리 → seniorId */
    @PostMapping("/seniors/link")
    public Views.Linked link(@RequestBody LinkRequest req, HttpServletRequest http) {
        String ip = com.meonjeobom.security.OpsLoginController.clientIp(http);
        if (linkTries.blocked(ip)) throw new com.meonjeobom.security.TooMany("여러 번 시도해서 10분 동안 막았어요");
        linkTries.fail(ip);
        Views.Linked l = accounts.linkParent(req.code());
        return new Views.Linked(l.seniorId(), l.name(), sessions.create(Sessions.Kind.SENIOR, l.seniorId(), null));
    }

    /** 당번 가입 (통장·이웃). 그 동에서 당번이 없는 가구를 맡는다 */
    @PostMapping("/helpers")
    public Views.Helper helper(@RequestBody HelperRequest req) {
        return accounts.signupHelper(req.name(), req.phone(), req.dong(), req.role());
    }

    public record SignupRequest(String name, String phone) {}

    public record JoinRequest(String inviteCode, String relation) {}

    public record LinkRequest(String code) {}

    public record HelperRequest(String name, String phone, String dong, String role) {}
}
