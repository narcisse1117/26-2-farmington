# API

앱·대시보드·서버가 이 문서를 기준으로 맞춘다. 서버를 다시 켜면 시연 가구 5곳으로 초기화된다 (메모리 저장).
틀린 순서로 부르면 `400 {"error": "이유"}`.

## 부모님 앱

| 화면 버튼 | 메서드 | 경로 |
| --- | --- | --- |
| 도와주세요 (5초 뒤) | POST | /api/senior/{seniorId}/sos |
| 저 괜찮아요 | POST | /api/senior/{seniorId}/ok |
| 오늘 외출해요 | POST | /api/senior/{seniorId}/outing |

## 자녀 앱

| 화면 | 메서드 | 경로 | 본문 |
| --- | --- | --- | --- |
| 홈 오늘 상태 카드 | GET | /api/guardian/parents/{seniorId}/status | |
| 무응답 확인 화면 | GET | /api/guardian/parents/{seniorId}/case | 진행 중인 건 없으면 204 |
| 통화 기록 탭 | GET | /api/guardian/parents/{seniorId}/log | |
| 무응답 화면 버튼 | POST | /api/guardian/cases/{caseId}/answer | `{"guardianId":101,"answer":"TRYING"}` |

`answer`: `TRYING` 직접 걸어 볼게요 · `REACHED` 통화 완료 · `NOT_REACHED` 걸었지만 안 받으심 · `CANT` 지금 못 해요 · `OUTING` 외출·외박 중

- `status` 응답은 앱 `ParentStatus(seniorId, name, status, updatedAt)` 모양 그대로이고 `state`, `lastCall`, `openCaseId`가 더 붙는다.
- `status` 값: 오늘 전화 전 · 평소와 같음 · 외출·외박 · 살펴볼 점 · 확인 필요 · 119 연락
- 다른 자녀가 이미 `TRYING`이면 400 "OO 님이 이미 확인 중". 자녀가 모두 `CANT`/`NOT_REACHED`면 당번에게 넘어간다.

## 당번 앱

| 화면 버튼 | 메서드 | 경로 | 본문 |
| --- | --- | --- | --- |
| 확인 요청 목록 | GET | /api/helper/{helperId}/requests | |
| 수락하기 | POST | /api/helper/{helperId}/cases/{caseId}/accept | |
| 지금 못 가요 | POST | /api/helper/{helperId}/cases/{caseId}/decline | |
| 도착했어요 | POST | /api/helper/{helperId}/cases/{caseId}/arrive | |
| 확인 결과 | POST | /api/helper/{helperId}/cases/{caseId}/result | `{"result":"OK"}` OK · ABSENT · NEED_HELP |
| 음성 보고 보내기 | POST | /api/helper/{helperId}/cases/{caseId}/report | `{"text":"받아 적은 글"}` |

## AI 안부전화

| 사용처 | 메서드 | 경로 | 설명 |
| --- | --- | --- | --- |
| 자녀 앱 | GET | /api/guardian/parents/{seniorId}/calls | AI 안부전화 기록 (최신순, 아래 CallView) |
| 자녀 앱·관제 시연 | POST | /api/guardian/parents/{seniorId}/calls | 지금 AI 안부전화 걸기. 전화는 서버가 건다. 1분 안에 다시 걸면 429 |

통화가 끝나면 `CheckAgent`가 5초마다 확인해서 결과를 아래 `/api/calls/{seniorId}/result`와 같은 규칙(`CareService.callResult`)으로 넘긴다. 앱이 통화 기록을 열지 않아도 관제에 뜬다.
- 안 받음·거절·실패 → 무응답 확인 건
- 부모님 말에 위급 표현 → 요약을 기다리지 않고 바로 119 단계 (AI의 질문 문장은 보지 않음)
- 그 밖에는 요약이 끝난 뒤 넘김. `followUps`가 있으면 '살펴볼 점'

### 결과 직접 넣기 (시연 제어·테스트용)

| 메서드 | 경로 | 본문 |
| --- | --- | --- |
| POST | /api/calls/{seniorId}/result | `{"answered":true,"transcript":"통화 전사","summary":"한 줄 요약","signals":["식사 거름"]}` |

- `answered:false` → 확인 건이 열리고 자녀 전원에게 동시 알림.
- `transcript`나 `summary`에 '넘어졌', '쓰러졌', '숨이 안' 같은 말이 있으면 AI 판단 없이 119 요청 먼저 (`care/AccidentRule.java`).
- `signals`가 있으면 '살펴볼 점' (확인 건은 열지 않음).

### CallView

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

## 관제 대시보드

| 메서드 | 경로 | 설명 |
| --- | --- | --- |
| GET | /api/ops/snapshot | 요약, 가구, 진행 중·끝난 확인 건, 최근 기록 |
| GET | /api/ops/households | 가구 목록 |
| GET | /api/ops/households/{id}/log | 가구 기록 |
| GET | /api/ops/cases/{caseId} | 확인 건 하나 |
| POST | /api/ops/cases/{caseId}/close | 관제 마감 `{"note":"…"}` |
| POST | /api/ops/reset | 시연 처음 상태로 |
| GET | /api/ops/stream | SSE. `change` 이벤트가 오면 snapshot 다시 읽기 |

## 확인 건 단계

```
무응답 → FAMILY(가족 확인) → HELPER_REQUESTED(당번 요청) → HELPER_ACCEPTED(가는 중) → HELPER_ARRIVED(도착) → CLOSED
'도와주세요' · 통화 중 사고 징후 · 당번 '도움 필요' → EMERGENCY(119 요청) → 관제 마감
```

부모님 '괜찮아요'·'외출해요', 자녀 '통화 완료'·'외출 중'이면 어느 단계든 바로 CLOSED (119 건은 관제만 마감).

## 시연 가구 (지어낸 값)

| seniorId | 이름 | 자녀 guardianId | 당번 helperId |
| --- | --- | --- | --- |
| 1 | 김순자 어머님 (다산동) | 101 김민지, 102 김민수 | 201 박영철 (통장) |
| 2 | 이복남 어머님 (약수동) | 103 이정훈 | 202 최은숙 (이웃) |
| 3 | 정말순 어머님 (황학동) | 104 정유진, 105 정우성, 106 정다은 | 203 한상호 (통장) |
| 4 | 최영수 아버님 (신당동) | 107 최지훈 | 204 오미경 (이웃) |
| 5 | 박금례 어머님 (청구동) | 108 박서연 | 205 윤재석 (통장) |

TODO: 인증, 푸시(FCM), 시간 초과 규칙(재전화·수락 대기), DB 저장
