package com.meonjeobom.api;

import com.meonjeobom.care.CareException;
import com.meonjeobom.incident.IsolationSupport;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 심리고립 비용: 받을 수 있는 정부 지원 (질문 하나로 대상 가리기) · 동네 안부 서비스. 가족만 */
@RestController
@RequestMapping("/api/guardian/incidents/{id}/support")
public class SupportController {
    private final IsolationSupport support;

    public SupportController(IsolationSupport support) { this.support = support; }

    @GetMapping
    public IsolationSupport.View view(@PathVariable long id) { return support.view(id); }

    /** body: guardianId, answer ("기초생활수급" · "기초연금만" · "둘 다 아니에요" · "잘 몰라요") */
    @PostMapping("/answer")
    public IsolationSupport.View answer(@PathVariable long id, @RequestBody Map<String, Object> body) {
        if (!(body.get("guardianId") instanceof Number n)) throw new CareException("guardianId 가 필요해요");
        return support.answer(id, n.longValue(), body.get("answer") == null ? null : body.get("answer").toString());
    }
}
