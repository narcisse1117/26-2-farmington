package com.meonjeobom.api;

import com.meonjeobom.care.CareService;
import com.meonjeobom.care.Views;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 당번(통장·이웃) 앱. 당번은 주소와 확인 요청만 받는다 (실시간 위치 없음). */
@RestController
@RequestMapping("/api/helper/{helperId}")
@RequiredArgsConstructor
public class HelperController {
    private final CareService care;

    /** 들어온 확인 요청 목록 */
    @GetMapping("/requests")
    public List<Views.CaseView> requests(@PathVariable long helperId) { return care.helperRequests(helperId); }

    @PostMapping("/cases/{caseId}/accept")
    public Views.CaseView accept(@PathVariable long helperId, @PathVariable long caseId) { return care.helperAccept(caseId, helperId); }

    /** '지금 못 가요' */
    @PostMapping("/cases/{caseId}/decline")
    public Views.CaseView decline(@PathVariable long helperId, @PathVariable long caseId) { return care.helperDecline(caseId, helperId); }

    @PostMapping("/cases/{caseId}/arrive")
    public Views.CaseView arrive(@PathVariable long helperId, @PathVariable long caseId) { return care.helperArrive(caseId, helperId); }

    /** result: OK(괜찮으세요) · ABSENT(안 계세요) · NEED_HELP(도움 필요) */
    @PostMapping("/cases/{caseId}/result")
    public Views.CaseView result(@PathVariable long helperId, @PathVariable long caseId, @RequestBody ResultRequest req) {
        return care.helperResult(caseId, helperId, req.result());
    }

    /** 음성 보고를 받아 적은 글 */
    @PostMapping("/cases/{caseId}/report")
    public Views.CaseView report(@PathVariable long helperId, @PathVariable long caseId, @RequestBody ReportRequest req) {
        return care.helperReport(caseId, helperId, req.text());
    }

    public record ResultRequest(String result) {}

    public record ReportRequest(String text) {}
}
