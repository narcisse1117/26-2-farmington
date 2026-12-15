package com.meonjeobom.api;

import com.meonjeobom.account.AccountService;
import com.meonjeobom.account.Views;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 가족 연결 (가입·부모님 등록·연결 번호·형제 초대·당번 가입). 해커톤이라 문자 인증은 없다 */
@RestController
@RequestMapping("/api/accounts")
@RequiredArgsConstructor
public class AccountController {
    private final AccountService accounts;

    /** 자녀 가입 겸 로그인 (같은 번호면 기존 계정과 등록한 부모님 목록) */
    @PostMapping("/guardians")
    public Views.Guardian signup(@RequestBody SignupRequest req) { return accounts.signupGuardian(req.name(), req.phone()); }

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
    public Views.Linked link(@RequestBody LinkRequest req) { return accounts.linkParent(req.code()); }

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
