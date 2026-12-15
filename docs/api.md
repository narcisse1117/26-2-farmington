# API 초안 (틀)

기획 확정 전 임시 목록. 앱·대시보드·서버가 이 문서를 기준으로 맞춤.

| 사용처 | 메서드 | 경로 | 설명 |
| --- | --- | --- | --- |
| 부모 앱 | POST | /api/senior/{seniorId}/sos | 신고 버튼 |
| 자녀 앱 | GET | /api/guardian/parents/{seniorId}/status | 부모 상태 |
| 자녀 앱 | GET | /api/guardian/parents/{seniorId}/calls | AI 안부전화 기록 (최신순, 아래 참고) |
| 자녀 앱 | POST | /api/guardian/parents/{seniorId}/calls | 시연용: 지금 AI 안부전화 걸기. 전화는 서버가 건다. 1분 안에 다시 걸면 429 |
| 관제 | GET | /api/ops/households | 관할 가구 목록 |
| 관제 | GET | /api/ops/stream | 실시간 이벤트 (SSE) |

## AI 안부전화 기록 (CallView)

```json
{
  "callId": "CA...",
  "startedAt": "2026-12-15T04:33:19Z",
  "status": "completed",          // queued, ringing, in-progress, completed, no-answer, busy, rejected, failed, canceled
  "statusLabel": "통화 완료",
  "durationSec": 67,
  "items": [{"label": "기상", "value": "오전 7시쯤"}, {"label": "컨디션", "value": "좋음"}],  // 기상·컨디션·식사·약·난방·내일 계획. Gemini 키가 없으면 []
  "summary": "한 줄 요약",
  "followUps": ["살펴볼 점"],
  "sentiment": "negative",
  "emergency": true,               // 부모님 말에 위급 표현(넘어졌, 못 일어나 등)이 있으면 true. 지금은 표시만 한다
  "emergencyWords": ["넘어졌"],
  "transcript": [{"who": "AI", "text": "..."}, {"who": "부모님", "text": "..."}],
  "done": true                     // false면 앱이 5초마다 다시 부른다
}
```

- 전화: 한국AI통신 관리형 에이전트 (`external/KatVoiceCall`, `.env`의 `KAT_*`)
- 항목 요약: Google Gemini (`agent/CallSummarizer`, `.env`의 `GEMINI_API_KEY`). 실패하면 한국AI통신 기본 요약
- 기록은 서버 메모리에만 있다 (서버를 끄면 사라짐). 부모님 번호는 시연용 `DEMO_PARENT_PHONE` 하나

TODO: 기획 확정 후 항목 추가, 인증 방식 결정
