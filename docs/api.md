# API

앱·대시보드·서버가 이 문서를 기준으로 맞춘다. 가입 정보는 DB에 남고, 확인 건·기록은 메모리라 서버를 다시 켜면 처음 상태가 된다.
틀린 순서로 부르면 `400 {"error": "이유"}`.

## 가족 연결 (가입)

DB(H2 파일, `backend/data/`)에 저장돼서 서버를 다시 켜도 남는다. 문자 인증은 없다 (해커톤). 잘못된 값은 `400 {"error": "이유"}`.

| 앱 화면 | 메서드 | 경로 | 본문 → 응답 |
| --- | --- | --- | --- |
| 자녀 로그인(가입) | POST | /api/accounts/guardians | `{"name","phone"}` → `{guardianId, name, parents:[Parent]}`. 같은 번호면 기존 계정 |
| 자녀 앱 다시 열 때 | GET | /api/accounts/guardians/{guardianId} | 위와 같음 |
| 부모님 연결 | POST | /api/accounts/guardians/{guardianId}/parents | `{"name":"김순자","title":"어머님","phone":"010-…","dong":"필동","address":"필동 2통","relation":"딸","careService":"NONE"}` → Parent |
| 형제 참여 | POST | /api/accounts/guardians/{guardianId}/join | `{"inviteCode":"LFP8N6","relation":"아들"}` → Parent |
| 부모님 앱 번호 네 자리 | POST | /api/accounts/seniors/link | `{"code":"3165"}` → `{seniorId, name}` |
| 당번 가입 | POST | /api/accounts/helpers | `{"name","phone","dong":"필동","role":"통장"}` → `{helperId, name, role, dong, households}` |

Parent: `{seniorId, name, dong, address, relation, linked, linkCode, inviteCode, careService, callTimes, status}`

- 앱은 여기서 받은 `seniorId`·`guardianId`·`helperId`로 아래 API들을 부른다 (지금 앱의 `seniorId = 1` 고정 대신).
- `careService`: `NONE` 없음 · `CUSTOM_CARE` 노인맞춤돌봄 · `EQUIPMENT` 응급안전안심 장비 → 400 (대상 아님)
- 등록하면 관제에 바로 뜬다. 그 동에 당번이 없으면 '미배정'이고, 가족이 모두 못 하면 관제가 직접 연락하는 건으로 뜬다. 당번이 가입하면 그 동 가구를 맡는다.
- AI 안부전화는 등록한 부모님 번호로 간다 (시연 가구 1~5는 `DEMO_PARENT_PHONE`). 자녀 앱에서 정한 안부전화 시간도 저장된다.
- 번호: 부모님 1001부터, 자녀·당번 10001부터 (시연 가구와 안 겹침)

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
| 자녀 앱 설정 | GET | /api/guardian/parents/{seniorId}/call-times | 안부전화 시간 `{"times":["07:00","21:00"]}` |
| 자녀 앱 설정 | PUT | /api/guardian/parents/{seniorId}/call-times | 같은 모양으로 저장. 하루 4번까지, 빈 목록이면 끔 |

**정해진 시각에 자동 발신:** `CallScheduler`가 20초마다 서울 시간을 보고, 자녀가 정한 시각이면 건다 (같은 분에 한 번).
실제 전화는 시연 가구 1번(`DEMO_PARENT_PHONE`)에만 간다. 시연 가구 1번은 처음에 시간이 비어 있다. 걸 때마다 발신 시간이 들므로 끄려면 시간을 모두 지우거나 `CARE_AUTO_CALL=false`.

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
  "done": true,                    // false면 앱이 5초마다 다시 부른다
  "script": "한파 대본",            // 특보 날 집중 확인 가구면 "한파 대본"·"폭염 대본", 평소엔 null
  "retry": false                   // 안 받으셔서 다시 건 전화면 true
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
| GET | /api/ops/weather | 지금 특보 (WeatherView) |
| POST | /api/ops/weather | 시연 제어: `{"kind":"COLD"}` 한파 · `HEAT` 폭염 · `NONE` 해제 · `LIVE` 기상청 실제 값으로 |

snapshot에 `weather`가 붙고, 가구(HouseholdView)와 확인 건(CaseView)에 `focus`(오늘 집중 확인), `risk`가 붙는다. 가구에는 `vulnerable`(예: "한랭 취약(난방비 부담)"), `missedCalls`, `lastActivity`도 있다.
진행 중인 확인 건은 119 → 위험 점수 높은 순 → 최근 순으로 온다.

## 관제 지도 (서울 전체)

| 메서드 | 경로 | 설명 |
| --- | --- | --- |
| GET | /api/map/live | 5분 캐시. `er`: 병원 id(hpid) → `{name, er, ward, surgery, updated}` (응급실·입원실·수술실 가용병상, 0 이하 = 없음), `missing`: `{total, dementia, dementiaSeoul, checked}` (실종경보 건수만, 개인정보 없음), `errors` |
| GET | /data/{name}.json | 고정 레이어. `dementia` 치매안심센터, `er` 응급실 위치, `fire119` 119안전센터, `police` 지구대·파출소, `ltc` 장기요양기관, `shelter` 한파쉼터, `oldman_spots` 보행노인 사고 다발지역 — 모두 `{title, source, items:[{name, lat, lng, gu, …}]}`. `dong` 행정동 GeoJSON (properties: `alone` 독거노인, `pop65`, `solo65` 65세+ 1인가구, `iso65` 외출·소통 모두 적은 65세+) |

고정 레이어는 `data-tools/build_layers.py`가 원본(다운로드 파일 폴더)과 공공 API로 만든다. 원본이 바뀌면 다시 돌리면 `static/data/`에 바로 쓴다. 건물은 `data-tools/build_buildings.py` → `static/data/buildings/{시군구코드}.json.gz`.

부모님 등록(`POST /api/accounts/guardians/{gid}/parents`)에 `address`(도로명·지번 주소)를 넣으면 서버가 카카오로 좌표와 행정동을 찾는다. `dong`은 비워도 된다(주소로 찾음). 가구(HouseholdView)·확인 건(CaseView)에 `lat`, `lng`가 붙고, 관제 지도는 확인 건이 생기면 그 집으로 옮겨 가까운 응급실(병상 있는 곳) 3곳·치매안심센터·(한파 특보 때) 한파쉼터를 잇는다. 시연 가구 좌표는 동 한가운데 근처 값.

## 한파·폭염 (분석 → 안부 → 판단 → 대응)

1. **분석** `WeatherWatch`: 10분마다 기상청 특보 현황(`DATA_GO_KR_KEY`)에서 서울이 든 한파·폭염 주의보·경보를 찾는다. 바뀌면 해당 날씨 취약 가구를 오늘 집중 확인 대상으로 올린다.
2. **안부** 집중 확인 가구에는 특보 대본(한국AI통신 `KAT_AGENT_ID_COLD`·`KAT_AGENT_ID_HEAT`)으로 건다. 한파는 난방부터, 폭염은 에어컨·선풍기·물부터 여쭌다. 요약 표의 '난방' 칸은 폭염 날 '더위 대비'.
3. **판단** `RiskRule` 점수표 (시연용 초안, 팀에서 숫자 정하기)

| 조건 | 점수 |
| --- | --- |
| 특보 중 + 해당 날씨 취약 | +2 |
| 안부전화 무응답 | +2 |
| 다시 건 전화도 무응답 | +3 |
| 오늘 활동 신호 없음 (받은 통화, 부모님 앱 버튼) | +1 |
| 특보 중 통화에서 걱정되는 말 | +2 |

7점 이상 위험 · 3점 이상 주의. 특보가 없으면 두 번 안 받아도 6점(주의)이라, 특보 날 취약 가구만 위험으로 올라간다.

4. **대응** 집중 확인 가구가 안 받으면 `CARE_RETRY_MINUTES`(기본 10)분 뒤 한 번 더 건다. 위험이 되면 '판단'·'대응' 기록을 남기고 상황실 맨 위로 올린다. 확인 담당자는 아직 정하는 중.

```json
// WeatherView
{"kind": "COLD", "kindLabel": "한파", "level": "경보", "title": "서울 한파경보", "active": true,
 "tempC": -12.0, "source": "시연", "at": "2026-12-18T20:55:00", "focusHouseholds": 2}
// risk
{"score": 8, "level": "DANGER", "label": "위험", "reasons": ["한파특보 · 한랭 취약(난방비 부담) +2", "안부전화 무응답 +2", "다시 건 전화도 무응답 +3", "오늘 활동 신호 없음 +1"]}
```

## 확인 건 단계

```
무응답 → FAMILY(가족 확인) → HELPER_REQUESTED(당번 요청) → HELPER_ACCEPTED(가는 중) → HELPER_ARRIVED(도착) → CLOSED
'도와주세요' · 통화 중 사고 징후 · 당번 '도움 필요' → EMERGENCY(119 요청) → 관제 마감
```

부모님 '괜찮아요'·'외출해요', 자녀 '통화 완료'·'외출 중'이면 어느 단계든 바로 CLOSED (119 건은 관제만 마감).

## 시연 가구 (지어낸 값)

| seniorId | 이름 | 자녀 guardianId | 당번 helperId | 날씨 취약 (문진 가정) |
| --- | --- | --- | --- | --- |
| 1 | 김순자 어머님 (다산동) · 실제 전화 가구 | 101 김민지, 102 김민수 | 201 박영철 (통장) | 한랭(난방비 부담), 폭염(에어컨 없음) |
| 2 | 이복남 어머님 (약수동) | 103 이정훈 | 202 최은숙 (이웃) | |
| 3 | 정말순 어머님 (황학동) | 104 정유진, 105 정우성, 106 정다은 | 203 한상호 (통장) | 한랭(오래된 주택·외풍) |
| 4 | 최영수 아버님 (신당동) | 107 최지훈 | 204 오미경 (이웃) | 폭염(옥탑방) |
| 5 | 박금례 어머님 (청구동) | 108 박서연 | 205 윤재석 (통장) | |

TODO: 인증, 푸시(FCM), 시간 초과 규칙(수락 대기), DB 저장, 가입 문진으로 날씨 취약 정하기
