package com.meonjeobom.api;

import com.meonjeobom.event.SseHub;
import com.meonjeobom.incident.IncidentService;
import com.meonjeobom.incident.IncidentViews.IncidentView;
import com.meonjeobom.incident.IncidentViews.SeniorIncidentView;
import com.meonjeobom.incident.Model.*;
import com.meonjeobom.incident.data.Profiles;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDate;
import java.util.List;

/** 사고 대응 v2 (docs/api.md "사고 대응"). 자녀 앱·부모님 앱이 같이 쓴다 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class IncidentController {
    private final IncidentService incidents;
    private final Profiles profiles;
    private final SseHub sse;
    private final com.meonjeobom.incident.DemoReplay replay;

    // ---------- 1. 동의 ----------
    public record ConsentBody(Boolean health, Boolean insurance, Boolean callSummary) {}

    @GetMapping({"/senior/{seniorId}/consent", "/guardian/parents/{seniorId}/consent"})
    public Consent consent(@PathVariable long seniorId) { return profiles.consent(seniorId); }

    /** 동의는 부모님 앱에서만 바꾼다 */
    @PutMapping("/senior/{seniorId}/consent")
    public Consent saveConsent(@PathVariable long seniorId, @RequestBody ConsentBody b) {
        return profiles.saveConsent(seniorId, b.health(), b.insurance(), b.callSummary());
    }

    // ---------- 2. 건강 ----------
    @GetMapping({"/guardian/parents/{seniorId}/health", "/senior/{seniorId}/health"})
    public Health health(@PathVariable long seniorId) { return profiles.health(seniorId); }

    @PutMapping({"/guardian/parents/{seniorId}/health", "/senior/{seniorId}/health"})
    public Health saveHealth(@PathVariable long seniorId, @RequestBody Health h) { return profiles.saveHealth(seniorId, h); }

    // ---------- 3. 보험 ----------
    @GetMapping({"/guardian/parents/{seniorId}/insurance", "/senior/{seniorId}/insurance"})
    public List<Policy> insurance(@PathVariable long seniorId) { return profiles.policies(seniorId); }

    /** 해커톤 범위: 캡처 읽기 대신 시연용 보험 2개를 등록한다 (부모님 앱 '캡처 올리기' 버튼이 부른다) */
    @PostMapping({"/senior/{seniorId}/insurance/demo", "/guardian/parents/{seniorId}/insurance/demo"})
    public List<Policy> demoInsurance(@PathVariable long seniorId) { return profiles.savePolicies(seniorId, profiles.demoPolicies()); }

    // ---------- 4. 사고 열기 ----------
    public record OpenBody(long guardianId, IncidentType type, String note, String hospital) {}
    public record TypeBody(long guardianId, IncidentType type, String note, String hospital) {}
    public record Who(long guardianId) {}

    @PostMapping("/guardian/parents/{seniorId}/incidents")
    public IncidentView open(@PathVariable long seniorId, @RequestBody OpenBody b) {
        return incidents.open(seniorId, b.guardianId(), b.type(), b.note(), b.hospital());
    }

    @GetMapping("/guardian/parents/{seniorId}/incident")
    public ResponseEntity<IncidentView> openOf(@PathVariable long seniorId) {
        return incidents.openView(seniorId).map(ResponseEntity::ok).orElse(ResponseEntity.noContent().build());
    }

    @PutMapping("/guardian/incidents/{id}/type")
    public IncidentView type(@PathVariable long id, @RequestBody TypeBody b) { return incidents.changeType(id, b.guardianId(), b.type(), b.note(), b.hospital()); }

    // ---------- 5. 사고 화면 ----------
    @GetMapping("/guardian/incidents/{id}")
    public IncidentView view(@PathVariable long id) { return incidents.view(id); }

    /** 바뀔 때마다 change 이벤트 ({"incidentId": n}). 오면 사고 화면을 다시 읽는다 */
    @GetMapping("/incidents/{id}/stream")
    public SseEmitter stream(@PathVariable long id) { return sse.open(); }

    public record ChooseBody(long guardianId, String name) {}

    @PostMapping("/guardian/incidents/{id}/first/choose")
    public IncidentView choose(@PathVariable long id, @RequestBody ChooseBody b) { return incidents.chooseFirst(id, b.guardianId(), b.name()); }

    public record MessageBody(long guardianId, String text) {}

    /** 가족 피드에 남기기 → timeline 에 들어간다 */
    @PostMapping("/guardian/incidents/{id}/messages")
    public IncidentView message(@PathVariable long id, @RequestBody MessageBody b) { return incidents.say(id, b.guardianId(), b.text()); }

    public record DeclineBody(long guardianId, String reason) {}

    @PostMapping("/guardian/incidents/{id}/roles/{roleId}/accept")
    public IncidentView accept(@PathVariable long id, @PathVariable long roleId, @RequestBody Who b) { return incidents.acceptRole(id, roleId, b.guardianId()); }

    @PostMapping("/guardian/incidents/{id}/roles/{roleId}/decline")
    public IncidentView decline(@PathVariable long id, @PathVariable long roleId, @RequestBody DeclineBody b) {
        return incidents.declineRole(id, roleId, b.guardianId(), b.reason());
    }

    @PostMapping("/guardian/incidents/{id}/roles/{roleId}/done")
    public IncidentView done(@PathVariable long id, @PathVariable long roleId, @RequestBody Who b) { return incidents.doneRole(id, roleId, b.guardianId()); }

    public record VoteBody(long guardianId, String option) {}

    @PostMapping("/guardian/incidents/{id}/decisions/{decisionId}/vote")
    public IncidentView vote(@PathVariable long id, @PathVariable long decisionId, @RequestBody VoteBody b) {
        return incidents.vote(id, decisionId, b.guardianId(), b.option());
    }

    public record DischargeBody(long guardianId, LocalDate date) {}

    @PostMapping("/guardian/incidents/{id}/discharge")
    public IncidentView discharge(@PathVariable long id, @RequestBody DischargeBody b) { return incidents.discharge(id, b.guardianId(), b.date()); }

    public record FoundBody(long guardianId, boolean hurt) {}

    @PostMapping("/guardian/incidents/{id}/found")
    public IncidentView found(@PathVariable long id, @RequestBody FoundBody b) { return incidents.found(id, b.guardianId(), b.hurt()); }

    @PostMapping("/guardian/incidents/{id}/close")
    public IncidentView close(@PathVariable long id, @RequestBody Who b) { return incidents.close(id, b.guardianId()); }

    // ---------- 6. 돈 (자녀 앱만) ----------
    public record SplitBody(long guardianId, String method) {}
    public record ContributionBody(long guardianId, String kind, Integer days, Long amount) {}

    @PostMapping("/guardian/incidents/{id}/money/split")
    public IncidentView split(@PathVariable long id, @RequestBody SplitBody b) { return incidents.requestSplit(id, b.guardianId(), b.method()); }

    @PostMapping("/guardian/incidents/{id}/money/contributions")
    public IncidentView contribute(@PathVariable long id, @RequestBody ContributionBody b) {
        return incidents.contribute(id, b.guardianId(), b.kind(), b.days(), b.amount());
    }

    @PostMapping("/guardian/incidents/{id}/money/split/agree")
    public IncidentView agree(@PathVariable long id, @RequestBody Who b) { return incidents.agreeSplit(id, b.guardianId()); }

    // ---------- 7. 부모님 화면 ----------
    @GetMapping("/senior/{seniorId}/incident")
    public ResponseEntity<SeniorIncidentView> senior(@PathVariable long seniorId) {
        return incidents.seniorView(seniorId).map(ResponseEntity::ok).orElse(ResponseEntity.noContent().build());
    }

    // ---------- 8. 관제 ----------
    @org.springframework.beans.factory.annotation.Value("${kat.api-key:}") private String katKey = "";
    @org.springframework.beans.factory.annotation.Value("${kat.account-id:}") private String katAccount = "";
    @org.springframework.beans.factory.annotation.Value("${kat.agent-id:}") private String katAgent = "";
    @org.springframework.beans.factory.annotation.Value("${kat.from-number:}") private String katFrom = "";
    @org.springframework.beans.factory.annotation.Value("${demo.parent-phone:}") private String demoPhone = "";
    @org.springframework.beans.factory.annotation.Value("${demo.mode:false}") private boolean demoMode;
    private final com.meonjeobom.incident.llm.Explainer explainer;

    /** 개발자용: 키가 채워졌는지만 알려 준다 (값은 절대 내보내지 않는다) */
    @GetMapping("/ops/status")
    public java.util.Map<String, Object> status() {
        boolean kat = !katKey.isBlank() && !katAccount.isBlank() && !katAgent.isBlank() && !katFrom.isBlank();
        return java.util.Map.of("gemini", explainer.enabled(), "demoMode", demoMode, "call", kat && !demoPhone.isBlank(), "demoPhoneSet", !demoPhone.isBlank());
    }

    @GetMapping("/ops/incidents")
    public List<IncidentView> all() { return incidents.allForOps(); }

    @GetMapping("/ops/incidents/{id}/agents")
    public java.util.Map<String, Object> agents(@PathVariable long id) { return incidents.agentsForOps(id); }

    /** 시연 재생. scenario: fracture · missing. speed: 대본 1초를 몇 배 빠르게 (기본 5). until: 대본의 이 초까지만 */
    @PostMapping("/ops/demo/replay")
    public java.util.Map<String, Object> replay(@RequestParam(defaultValue = "fracture") String scenario,
                                                @RequestParam(defaultValue = "5") double speed,
                                                @RequestParam(required = false) Integer until) {
        replay.start(scenario, speed, until);
        return java.util.Map.of("started", scenario);
    }

    /** 사고 건을 모두 지우고 시연 가구를 처음 값으로 */
    @PostMapping("/ops/incidents/reset")
    public java.util.Map<String, Object> reset() {
        incidents.reset();
        return java.util.Map.of("reset", true);
    }
}
