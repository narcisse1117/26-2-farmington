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
    private final com.meonjeobom.incident.CallWatchAgent watch;
    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.incident.MissingKit missingKit;
    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.incident.MissingSearch missingSearch;
    @org.springframework.beans.factory.annotation.Autowired(required = false) private com.meonjeobom.incident.MoodCheck moodCheck;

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

    private final com.meonjeobom.incident.llm.InsuranceReader insuranceReader;

    /** 보험 앱 '보장내용' 캡처(스크롤 캡처 1장 또는 여러 장) → Gemini 가 읽어 보험·담보로 등록. 이미지는 저장하지 않는다 */
    @PostMapping(value = {"/senior/{seniorId}/insurance/images", "/guardian/parents/{seniorId}/insurance/images"}, consumes = "multipart/form-data")
    public List<Policy> uploadInsurance(@PathVariable long seniorId, @RequestParam("images") List<org.springframework.web.multipart.MultipartFile> images) {
        profiles.policies(seniorId); // 보험 동의가 없으면 여기서 400
        if (images.size() > 10) throw new com.meonjeobom.care.CareException("캡처는 10장까지 올릴 수 있어요");
        List<com.meonjeobom.incident.llm.Explainer.Image> list = new java.util.ArrayList<>();
        for (var f : images) {
            String mime = f.getContentType() == null ? "image/png" : f.getContentType();
            if (!mime.startsWith("image/")) throw new com.meonjeobom.care.CareException("이미지 파일만 올릴 수 있어요");
            try { list.add(new com.meonjeobom.incident.llm.Explainer.Image(mime, f.getBytes())); }
            catch (java.io.IOException e) { throw new com.meonjeobom.care.CareException("캡처를 받지 못했어요"); }
        }
        return profiles.savePolicies(seniorId, insuranceReader.read(list));
    }

    /** 시연용 보험 2개를 등록한다 (AI 키가 없거나 실제 보험을 쓰지 않을 때) */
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

    public record BookedBody(long guardianId, LocalDate date) {}

    /** 인지장애: 치매안심센터 검진을 예약했어요 (센터는 first/choose 로 먼저 고름) */
    @PostMapping("/guardian/incidents/{id}/booked")
    public IncidentView booked(@PathVariable long id, @RequestBody BookedBody b) { return incidents.booked(id, b.guardianId(), b.date()); }

    /** 심리고립: 어머님과 연락이 닿았어요 → 연락 사다리 멈춤 */
    @PostMapping("/guardian/incidents/{id}/reached")
    public IncidentView reached(@PathVariable long id, @RequestBody Reached b) {
        IncidentService.ReachCause cause = null;
        if (b.cause() != null && !b.cause().isBlank()) {
            try { cause = IncidentService.ReachCause.valueOf(b.cause().trim().toUpperCase()); }
            catch (IllegalArgumentException e) { throw new com.meonjeobom.care.CareException("cause 는 PHONE · OUTING · SLEEP · OTHER 중 하나"); }
        }
        return incidents.reached(id, b.guardianId(), cause);
    }

    /** cause: PHONE 휴대폰 문제 · OUTING 외출 · SLEEP 주무심 · OTHER 기타 (없어도 됨) */
    public record Reached(long guardianId, String cause) {}

    /** 시연: 연락 사다리를 다음 단계로 (원래는 정해진 시간이 지나면 저절로) */
    @PostMapping("/ops/incidents/{id}/ladder/next")
    public IncidentView ladderNext(@PathVariable long id) { return incidents.nextLadderStep(id); }

    public record FoundBody(long guardianId, boolean hurt) {}

    @PostMapping("/guardian/incidents/{id}/found")
    public IncidentView found(@PathVariable long id, @RequestBody FoundBody b) { return incidents.found(id, b.guardianId(), b.hurt()); }

    @PostMapping("/guardian/incidents/{id}/close")
    public IncidentView close(@PathVariable long id, @RequestBody Who b) { return incidents.close(id, b.guardianId()); }

    // ---------- 5-1. 행정 신청서 초안 ----------
    @GetMapping("/guardian/incidents/{id}/forms")
    public List<com.meonjeobom.incident.AdminForms.FormView> forms(@PathVariable long id) { return incidents.forms(id); }

    @PostMapping("/guardian/incidents/{id}/forms/{formId}/submitted")
    public List<com.meonjeobom.incident.AdminForms.FormView> formSubmitted(@PathVariable long id, @PathVariable String formId, @RequestBody Who b) {
        return incidents.formSubmitted(id, b.guardianId(), formId);
    }

    /** 실종: 경찰에게 들은 진행 상황 → 가족 모두에게 같은 내용 (푸시) */
    @PostMapping("/guardian/incidents/{id}/police")
    public IncidentView police(@PathVariable long id, @RequestBody PoliceBody b) { return incidents.policeUpdate(id, b.guardianId(), b.text()); }
    public record PoliceBody(long guardianId, String text) {}

    /** 가족 승인 → 행정 에이전트가 대신 보냄 (시연: 실제 기관에는 안 나감) */
    @PostMapping("/guardian/incidents/{id}/forms/{formId}/approve")
    public List<com.meonjeobom.incident.AdminForms.FormView> formApprove(@PathVariable long id, @PathVariable String formId, @RequestBody Who b) {
        return incidents.formApproved(id, b.guardianId(), formId);
    }

    /** 완료 보고서 (가족만): 감지 → 병원 → 지원 제도·신청 → 비용·분담 → 역할 → 회복 → 남은 일 */
    @GetMapping("/guardian/incidents/{id}/report")
    public com.meonjeobom.incident.IncidentReport.Report report(@PathVariable long id, @RequestParam long guardianId) {
        return incidents.report(id, guardianId);
    }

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
    private final com.meonjeobom.security.OpsLock opsLock;
    private final com.meonjeobom.security.AppAuth appAuth;
    private final com.meonjeobom.push.PushSender pushSender;
    private final com.meonjeobom.push.Notifier notifier;
    private final com.meonjeobom.push.Devices devices;

    /** 개발자용: 최근 푸시 (보낼 대상 자녀 번호와 잠금 화면 글) */
    @GetMapping("/ops/pushes")
    public List<com.meonjeobom.push.Notifier.Sent> pushes() { return notifier.recent().stream().limit(10).toList(); }

    /** 개발자용: 키가 채워졌는지만 알려 준다 (값은 절대 내보내지 않는다) */
    @GetMapping("/ops/status")
    public java.util.Map<String, Object> status() {
        boolean kat = !katKey.isBlank() && !katAccount.isBlank() && !katAgent.isBlank() && !katFrom.isBlank();
        return java.util.Map.ofEntries(java.util.Map.entry("gemini", explainer.enabled()), java.util.Map.entry("geminiLimited", explainer.enabled() && !explainer.available()), java.util.Map.entry("demoMode", demoMode),
                java.util.Map.entry("call", kat && !demoPhone.isBlank()), java.util.Map.entry("demoPhoneSet", !demoPhone.isBlank()),
                java.util.Map.entry("opsLocked", opsLock.locked()), java.util.Map.entry("push", pushSender.enabled()),
                java.util.Map.entry("authRequired", appAuth.required()),
                java.util.Map.entry("pushDevices", devices.count("GUARDIAN")), java.util.Map.entry("parentDevices", devices.count("SENIOR")),
                java.util.Map.entry("geminiUse", explainer.stats()));
    }

    @GetMapping("/ops/incidents")
    public List<IncidentView> all() { return incidents.allForOps(); }

    @GetMapping("/ops/incidents/{id}/agents")
    public java.util.Map<String, Object> agents(@PathVariable long id) { return incidents.agentsForOps(id); }

    /** 시연 재생. scenario: fracture · acute · missing · cognitive · isolation. speed: 대본 1초를 몇 배 빠르게 (기본 5). until: 대본의 이 초까지만 */
    @PostMapping("/ops/demo/replay")
    public java.util.Map<String, Object> replay(@RequestParam(defaultValue = "fracture") String scenario,
                                                @RequestParam(defaultValue = "5") double speed,
                                                @RequestParam(required = false) Integer until,
                                                @RequestParam(required = false) Long manual) {
        replay.start(scenario, speed, until, manual);
        return java.util.Map.of("started", scenario);
    }

    /** 시연: 실제 전화 없이 안부전화가 끝난 것처럼 부모님 말을 넣는다. 안부전화 에이전트가 실제와 똑같이 판단한다 */
    public record DemoCallBody(String text) {}

    @PostMapping("/ops/demo/call")
    public com.meonjeobom.incident.CallWatchAgent.Heard demoCall(@RequestBody DemoCallBody b) {
        return watch.hearDemoCall(profiles.demoSeniorId(), b.text());   // 통화 기록에도 남김
    }

    /** 안부전화 위험 신호 평가: 문장 30개를 규칙만 / 규칙+Gemini 로 돌려 맞힌 수 (사고는 열지 않음) */
    @GetMapping("/ops/eval/redflag")
    public com.meonjeobom.incident.CallWatchAgent.Eval evalRedFlag() { return watch.evaluate(profiles.demoSeniorId()); }

    /** 사고 건을 모두 지우고 시연 가구를 처음 값으로 */
    /** 시연: 효도 알림(원래 매일 19시)을 지금 보낸다 → {sent: 건수} */
    @PostMapping("/ops/demo/hyodo")
    public java.util.Map<String, Integer> hyodo() { return java.util.Map.of("sent", incidents.hyodoNow()); }

    @PostMapping("/ops/incidents/reset")
    public java.util.Map<String, Object> reset() {
        replay.stop();   // 돌고 있는 시연 재생도 멈춘다
        replay.clearDemoState();   // 모의 위기정보 · 안부 주의 · 생활 신호
        incidents.reset();
        if (missingKit != null) missingKit.reset(); // 실종 신고 정보·경보 확인도 처음 값으로
        if (missingSearch != null) missingSearch.reset(); // 수색 위치·찾아본 곳
        if (moodCheck != null) moodCheck.reset(); // 실종 뒤 마음 체크
        return java.util.Map.of("reset", true);
    }
}
