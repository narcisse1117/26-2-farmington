package com.meonjeobom.api;

import com.meonjeobom.care.CareService;
import com.meonjeobom.care.Views;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * AI 안부전화 결과 받는 곳. 전화 모듈(VoiceCallPort 구현)이 통화가 끝나면 여기로 넣는다.
 * 시연 제어 화면의 버튼도 같은 주소를 부른다.
 */
@RestController
@RequestMapping("/api/calls")
@RequiredArgsConstructor
public class CallController {
    private final CareService care;

    /**
     * answered: 받았는지 · transcript: 통화 전사 (사고 징후 규칙이 여기서 말을 찾음)
     * summary: 한 줄 요약 · signals: 이상 신호 (예: "식사 거름", "기침")
     */
    @PostMapping("/{seniorId}/result")
    public Views.HouseholdView result(@PathVariable long seniorId, @RequestBody CallResultRequest req) {
        return care.callResult(seniorId, req.answered(), req.transcript(), req.summary(), req.signals());
    }

    public record CallResultRequest(boolean answered, String transcript, String summary, List<String> signals) {}
}
