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

    /** 대본을 골라 건다. 특보 날 집중 확인 가구는 한파·폭염 대본을 쓴다 */
    default String startCall(String to, Script script) { return startCall(to); }

    /** 이 통화에만 붙일 안내(말벗 대화·지난 통화에서 이어 물어볼 것)와 함께 건다. 지원하지 않는 구현은 안내 없이 건다 */
    default String startCall(String to, Script script, String instruction) { return startCall(to, script); }

    /** AI 대본. 통화사 에이전트 하나가 대본 하나다 */
    enum Script {
        NORMAL(null), COLD("한파 대본"), HEAT("폭염 대본");

        public final String label;

        Script(String label) { this.label = label; }
    }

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
