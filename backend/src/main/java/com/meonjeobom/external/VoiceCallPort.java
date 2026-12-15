package com.meonjeobom.external;

import java.util.List;

/**
 * AI 안부전화. 전화는 서버만 건다 (앱은 걸지 않는다).
 * 구현: {@link KatVoiceCall} (한국AI통신 관리형 에이전트)
 */
public interface VoiceCallPort {

    /** 설정(키·번호·에이전트)이 모두 있는지 */
    boolean ready();

    /** 전화를 걸고 통화 ID를 돌려준다. 연결 결과는 {@link #fetch}로 본다. */
    String startCall(String to);

    /** 통화 상태·대화 기록·요약. 기록과 요약은 통화가 끝나고 몇 초 뒤에 생긴다. */
    CallResult fetch(String callId);

    record CallResult(
            String callId,
            String status,        // queued, ringing, in-progress, completed, no-answer, busy, rejected, failed, canceled
            Integer durationSec,
            String hangupCause,
            List<Line> transcript, // null이면 아직 없음
            Summary summary       // null이면 아직 없음
    ) {}

    /** speaker는 통화사 값(speaker_0 등). 누가 AI인지는 쓰는 쪽에서 정한다. */
    record Line(String speaker, String text) {}

    record Summary(String core, List<String> followUps, String sentiment) {}
}
