package com.meonjeobom.api;

import com.meonjeobom.incident.SocialMatch;
import com.meonjeobom.incident.data.Profiles;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 심리고립 치료·회복: 가까운 복지관 맞춤 연결 (봄이가 어머님께 여쭤봄 → 자녀가 물어보기 → 첫 방문 같이) */
@RestController
@RequestMapping("/api")
public class SocialController {
    private final SocialMatch social;
    private final Profiles profiles;

    public SocialController(SocialMatch social, Profiles profiles) { this.social = social; this.profiles = profiles; }

    public record Who(long guardianId) {}
    public record Found(long guardianId, String program) {}

    @GetMapping("/guardian/incidents/{id}/social")
    public SocialMatch.View view(@PathVariable long id) { return social.view(id); }

    /** "제가 물어볼게요" */
    @PostMapping("/guardian/incidents/{id}/social/take")
    public SocialMatch.View take(@PathVariable long id, @RequestBody Who body) { return social.take(id, body.guardianId()); }

    /** 물어본 결과 (프로그램 · 요일 · 시간) */
    @PostMapping("/guardian/incidents/{id}/social/found")
    public SocialMatch.View found(@PathVariable long id, @RequestBody Found body) { return social.found(id, body.guardianId(), body.program()); }

    /** 첫 방문 다녀옴 */
    @PostMapping("/guardian/incidents/{id}/social/joined")
    public SocialMatch.View joined(@PathVariable long id, @RequestBody Who body) { return social.joined(id, body.guardianId()); }

    /** 시연: 봄이가 오늘 다시 여쭤보게 */
    @PostMapping("/ops/demo/social-ask")
    public Map<String, Object> demoAsk() { return social.demoAsk(profiles.demoSeniorId()); }
}
