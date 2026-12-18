# API

앱·대시보드·서버가 이 문서를 기준으로 맞춘다. 가입 정보·사고·동의·보험·통화 기록은 DB에 남아 서버를 다시 켜도 그대로다.
틀린 순서로 부르면 `400 {"error": "이유"}`.

## 개인정보 보관

- 어머님이 동의를 거두면(`PUT /api/senior/{id}/consent`에 `health:false`·`insurance:false`) 그 정보는 숨기는 게 아니라 **지운다**. 다시 동의하면 처음부터 다시 넣는다
- 마친 사고는 마지막 기록부터 90일(`RETENTION_CLOSED_INCIDENT_DAYS`), AI 통화 기록(전사 포함)은 30일(`RETENTION_CALL_DAYS`)이 지나면 매일 새벽에 지운다
- 오류 응답은 `{"error":"이유"}`만. 예상 못 한 오류는 `500 {"error":"잠시 문제가 생겼어요 (번호)"}`이고 자세한 내용은 서버 로그에만 남는다
- `/api/**` 응답은 `Cache-Control: no-store`

## 로그인과 권한 (앱이 먼저 할 일)

앱은 로그인해서 받은 `token`을 모든 요청에 `Authorization: Bearer <token>`으로 보낸다. 토큰은 기기에 안전하게(EncryptedSharedPreferences 등) 두고 180일 쓴다.

| 화면 | 메서드 | 경로 | 본문 → 응답 |
| --- | --- | --- | --- |
| 번호 입력 | POST | /api/auth/code | `{"phone":"010-1234-5678"}` → `{sent, expiresIn:300, devCode?}` |
| 인증 번호 6자리 | POST | /api/auth/verify | `{"phone","code"}` → `{token, kind, guardianId, seniorId, parents?:[{seniorId,name}], name?, phone?}` |
| 앱 다시 열 때 | GET | /api/auth/me | (토큰) → 위와 같은 모양에서 `token`만 빠짐. 401이면 로그인 화면으로 |
| 로그아웃 | POST | /api/auth/logout | (토큰) `{"deviceToken"?}` → `{ok}`. 이 기기 푸시도 끊음 |
| Firebase 전화 인증 | POST | /api/auth/firebase | `{"idToken"}` (앱이 Firebase SDK로 문자 인증 뒤 `user.getIdToken()`) → verify 와 같음. 서버에 Firebase 키가 없으면 503 |
| 푸시 받을 기기 | PUT | /api/auth/device | (자녀·부모님 토큰) `{"token":"<FCM 등록 토큰>"}` → `{ok, push}`. 로그인 직후와 `onNewToken` 때마다. 로그인 토큰을 아직 안 쓰는 시연(`AUTH_REQUIRED=false`)에서는 토큰 없이 `{"token", "guardianId"}` 또는 `{"token", "seniorId"}` (없는 번호면 400, 둘 다 없으면 401) |

- `kind`: `GUARDIAN` 가입한 자녀 → 홈으로 · `PHONE` 인증만 함 → 이름 입력 후 `POST /api/accounts/guardians` (같은 토큰으로, **인증한 번호로만**. 가입하면 그 토큰이 자녀 토큰이 된다) · `SENIOR` 부모님 폰
- 부모님 폰은 문자 인증 대신 자녀가 알려 준 **연결 번호 네 자리**로 들어온다: `POST /api/accounts/seniors/link` 응답의 `token`을 저장. 연결 번호는 **한 번만** 쓸 수 있다. 폰을 바꾸면 자녀 앱에서 `POST /api/accounts/guardians/{guardianId}/parents/{seniorId}/link-code`로 새 번호를 받는다
- 시연 번호(서버 `DEMO_LOGIN=true`, 기본): `010-0000-0101`·`0102`·`0103` → 시연 가구 자녀 김민지·김민수·김민서, `010-0000-0001` → 시연 부모님(김순자). 인증 번호는 `000000`, 문자는 안 감
- `devCode`: 문자 업체가 아직 없어서, 서버가 `AUTH_SHOW_CODE=true`일 때만 응답에 인증 번호를 실어 준다 (개발·시연용)
- 실제 서비스 로그인 순서: 앱이 Firebase 전화 인증으로 문자 확인 → `POST /api/auth/firebase` → 우리 토큰. `/api/auth/code`·`verify`는 시연·개발용으로 남긴다
- 막힘: 같은 번호는 한 시간에 인증 번호 5번, 인증 번호를 5번 틀리면 `429` (새로 받기), 연결 번호는 같은 주소에서 10분에 10번

권한 (토큰을 보냈을 때. 서버 `AUTH_REQUIRED=true`면 토큰이 없을 때도 `401`):

| 경로 | 쓸 수 있는 사람 |
| --- | --- |
| `/api/guardian/parents/{seniorId}/**`, `/api/guardian/incidents/{id}/**` | 그 부모님에 연결된 자녀 (부모님 토큰은 안 됨: 돈 화면) |
| `/api/senior/{seniorId}/**` | 그 부모님 폰. 자녀는 읽기(GET)와 `/insurance/**`만 (동의 바꾸기·도와주세요·말벗은 부모님만) |
| `/api/accounts/guardians/{guardianId}/**` | 그 자녀 |
| 본문의 `guardianId` | 로그인한 자녀와 같아야 함 (남의 이름으로 투표·거절 못 함) |

- `401 {"error"}`: 토큰이 없거나 만료·로그아웃 → 로그인 화면 · `403`: 다른 가족 것 · `404`: 없는 사고
- 관제 키(`X-Ops-Key`나 대시보드 로그인)가 있으면 모두 통과
- 서버 `AUTH_REQUIRED=false`(지금 기본)면 토큰 없는 요청도 받는다. 앱이 토큰을 보내기 시작하면 `true`로 바꾼다

### 푸시 알림 (FCM)

서버가 사고 진행에 맞춰 자녀 기기로 보낸다. 앱은 알림 채널 `incident`(중요도 높음)를 만들어 둔다.

- 보내는 때: 사고가 열림(연 사람 빼고. 안부전화 에이전트가 열면 모두에게 `"… · 응급 신호"`, 본문은 119를 먼저 안내했다는 말만이고 들은 증상은 넣지 않음) · 가족 조율 에이전트의 말(역할 나눔·다시 제안·결정 필요·확정·연락 사다리, 모두에게) · 가족이 한 일·쓴 말(그 사람 빼고)
- 안 보내는 것: 치료·비용·행정·예방 에이전트 결과 (금액·병명이 잠금 화면에 뜨지 않게, 앱에서 본다)
- 모양: `notification {title:"김순자 어머님 · 가족 조율", body}` + `data {kind:"INCIDENT", incidentId, seniorId}`. 같은 사고 알림도 앞 것을 덮지 않고 차례로 쌓인다 (`tag`를 쓰지 않음). 누르면 `incidentId`의 사고 화면으로
- 앱을 지운 기기 토큰은 서버가 알아서 지운다

## 사고 대응 (v2 메인 기능, 서버 구현됨)

> 기획 v2: 부모님이 다치거나 일이 생기면, 흩어진 자녀들이 무엇을·누가·언제까지 할지 한 화면에서 같이 정한다.
> 사고 건·동의·건강·보험은 메모리에 둔다 (서버를 다시 켜면 시연 가구 처음 값). 시연 가구는 seniorId 1, 자녀 101 김민지(중구) · 102 김민수(부산) · 103 김민서(성남).
> 아래 JSON의 이름·금액·병원은 모두 예시 값. '당번 앱', '한파·폭염', 위험 점수는 이전 기획이라 정리 예정. 가족 연결(가입)·부모님 앱 SOS·AI 안부전화는 그대로 쓴다.

### 흐름

```
(평소) 등록 → 어머님 동의(항목별) → 보험 캡처 등록
(사고) 입구(부모님 SOS · 자녀 '사고 났어요' · 안부전화 무응답) → 사고 건(Incident) 열림
     → 첫 칸(응급실 · 112 · 검진 예약 · 연락 사다리)
     → 비용 · 행정 · 치료회복 에이전트 동시 실행 → 중재 에이전트가 역할 카드 · 결정 카드 생성
     → 자녀 수락·투표 → (퇴원 통보 오면 다시 계획) → 돈 · 마감 → 예방(다음 입구로)
```

### 사고 종류 `type`

| 값 | 이름 | 입원형 | 첫 칸 |
| --- | --- | --- | --- |
| `FRACTURE` | 외상골절 | O | 응급실 병상 · 가까운 병원 |
| `ACUTE` | 급성통증 (뇌졸중·심근경색 등) | O | 응급실 병상 · 행정(산정특례)이 비용보다 먼저: 산정특례면 급여 본인부담 20%→5%로 계산, 퇴원 뒤 재활병원/집+외래 결정 카드 |
| `MISSING` | 안전실종 | X | 112 신고 · 가까운 지구대 |
| `COGNITIVE` | 인지장애 | X | 지금 판단 · 갑자기 생겼으면 섬망부터 (119 · 치매상담콜센터 1899-9988 · 가까운 치매안심센터) |
| `ISOLATION` | 심리고립 | X | 연락 사다리 (0 다른 생존 신호 확인 → 자녀 알림 → 주민센터 → 119) |

비입원형도 입원·요양으로 넘어가면 `admitted: true`가 되고 입원형과 같은 흐름을 탄다.

### 에이전트 `agent`

`CARE` 치료·회복 · `COST` 비용 · `ADMIN` 행정 · `MEDIATOR` 중재 · `PREVENT` 예방. 사고마다 해당 없는 단계는 `SKIPPED` (예: 실종은 다치지 않았으면 `COST` 생략).

모든 플레이북의 첫 단계는 `detect`(예방 에이전트의 감지 보고)다. 안부전화·말벗·SOS·무응답·가족 메모 중 어디서 무엇을 감지했고 어떤 판정(코드 규칙)으로 열었는지를 `PREVENT` 줄에 남기고, 첫 칸(`first`)이 그 결과를 받아 시작한다. 그래서 사고가 열리면 `PREVENT`는 바로 `DONE`이 되고, 퇴원 뒤 재발 방지 단계에서 다시 돈다. 증상 낱말은 이 줄에 쓰지 않는다 (근거 구절은 가족 화면 경고 카드에만).

### 1. 어머님 동의 (부모님 앱)

| 화면 | 메서드 | 경로 | 본문 → 응답 |
| --- | --- | --- | --- |
| 동의 화면 열기 | GET | /api/senior/{seniorId}/consent | → Consent |
| 동의 저장 | PUT | /api/senior/{seniorId}/consent | `{"health":true,"insurance":true,"callSummary":false}` → Consent |
| 자녀 앱에서 보기 | GET | /api/guardian/parents/{seniorId}/consent | → Consent (읽기만) |

```json
// Consent
{"basic": true,            // 주소·연락처·자녀 연결. 필수 (끌 수 없음)
 "health": true,           // 복용약·지병·알레르기 → 119 신고·약 카드
 "insurance": true,        // 보험 캡처 → 청구 가능 항목 계산
 "callSummary": false,     // AI 안부전화 내용 요약
 "notice": "보험 정보로 자녀들이 병원비·간병비를 계산하고 나눕니다. 그 의논은 어머님 화면에는 나오지 않습니다.",
 "updatedAt": "2026-12-16T10:00:00"}
```

- 동의 안 한 항목은 서버가 쓰지 않는다 (예: `insurance:false`면 보험 조회·등록 400, 비용 에이전트는 보험 0으로 계산, `health:false`면 약 카드 없음).
- 본문에 없는 항목은 그대로 둔다. 동의는 부모님 앱 경로로만 바꾼다.
- `notice`는 동의 화면에 그대로 보여 준다 (무엇을 숨기는지가 아니라 숨긴다는 사실을 알림).

### 2. 건강 정보 (자녀 앱, `health` 동의 필요)

| 화면 | 메서드 | 경로 | 본문 |
| --- | --- | --- | --- |
| 약·지병 보기 | GET | /api/guardian/parents/{seniorId}/health | |
| 약·지병 저장 | PUT | /api/guardian/parents/{seniorId}/health | `{"medicines":["아모디핀 5mg 아침"],"conditions":["고혈압"],"allergies":["페니실린"],"hospital":"성모내과","bloodType":"A형 Rh+","careGrade":"없음"}`. 보내지 않은 칸(null)은 그대로 |
| 약·지병 저장 (부모님 앱) | PUT | /api/senior/{seniorId}/health | 위와 같음 (지금 앱은 자녀 쪽에서만 넣는다) |
| 지병 찾기 | GET | /api/catalog/conditions?q=당뇨&limit=12 | → `[{"name":"2형 당뇨병","code":"E11","group":"내분비·대사"}]` |
| 알레르기 찾기 | GET | /api/catalog/allergies?q=계란 | → `[{"name":"알류(달걀 등)","code":null,"group":"식품"}]` |

- `bloodType`: `A형 Rh+`·`A형 Rh-`·`B형 …`·`O형 …`·`AB형 …`·`모름` · `careGrade`: `없음`·`1등급`~`5등급`·`인지지원등급`·`신청 중`·`모름`. 그 밖의 값은 400
- 약·건강·보험은 **자녀 앱에서만** 넣는다 (부모님은 동의만). 보험 캡처는 `POST /api/guardian/parents/{seniorId}/insurance/images`

### 2-2. 회복 기록 · 회복 경과 리포트 (치료·회복 + 예방)

| 화면 | 메서드 | 경로 | 본문 → 응답 |
| --- | --- | --- | --- |
| 부모님 '오늘 할 일' | GET | /api/senior/{seniorId}/today | → `{date, medicines:[…], medsTaken:[…], feel, exercise, recovering}` |
| 누르기 | POST | /api/senior/{seniorId}/today | `{"kind":"MED","value":"아모디핀 5mg 아침","done":true}` · `{"kind":"FEEL","value":"아파요"}` (좋아요·보통·아파요) · `{"kind":"EXERCISE","done":true}` → 위와 같음 |
| 자녀 '회복' 탭 | GET | /api/guardian/parents/{seniorId}/recovery?days=7 | → `{from, to, medsTaken, medsExpected, adherence(%), feel:{좋아요,보통,아파요}, exerciseDays, recordedDays, days:[{date, medsTaken, medsTotal, feel, exercise, recorded}], flags:[…], headline, source}` |

- 숫자는 서버 코드가 센다. '약·지병' 공유가 꺼져 있으면 리포트는 400
- '아파요'를 누르면 바로 가족 모두에게 푸시, 진행 중인 사고가 있으면 기록에 PREVENT 줄. 매주 월요일 아침 주간 회복 경과 푸시
- 기록은 60일 지나면 지운다. 부모님 등록 해제·탈퇴 때 함께 지운다

### 2-3. 복약표 · 약 안전 확인 (치료·회복)

| 화면 | 메서드 | 경로 | 응답 |
| --- | --- | --- | --- |
| 자녀 '회복' 탭 | GET | /api/guardian/parents/{seniorId}/medications | `{schedule:{아침:[…],점심:[…],저녁:[…],"자기 전":[…],"시간 미정":[…]}, check:{elderly:[{med, ingredient, why}], pairs:[{a, b, why}], live, source}}` (약·지병 동의 없으면 400) |

- 복약표: 약 이름에 붙은 아침·점심·저녁·자기 전·하루 두/세 번으로 코드가 나눈다. 부모님 `GET /api/senior/{id}/today`에도 `schedule`이 온다
- 노인주의: 식약처 DUR 품목정보에서 내려받아 둔 노인주의 성분 112개(`catalog/dur_elderly.json`)와 대조
- 병용금기: 서버에 `DATA_GO_KR_KEY`가 있으면 식약처 DUR API(`DURPrdlstInfoService03`)로 약마다 찾아 다른 등록 약과 짝을 맞춘다 (하루 동안 기억, 실패하면 노인주의만)
- 사고가 나면 치료·회복 에이전트의 `durElderly` 단계가 같은 대조 결과를 레인에 남긴다. 주의 문구는 자녀 화면에만

### 2-1. 가족 설정 · 주소 찾기 (자녀 앱)

| 화면 | 메서드 | 경로 | 본문 → 응답 |
| --- | --- | --- | --- |
| 설정 읽기 | GET | /api/guardian/parents/{seniorId}/settings | → `{retryMinutes, contactOrder:[101,102,103], contactNames:["김민지",…], handoffMinutes}` |
| 설정 바꾸기 | PUT | /api/guardian/parents/{seniorId}/settings | `{"retryMinutes":10}` · `{"contactOrder":[103,101,102]}` · `{"handoffMinutes":5}` (보낸 것만 바뀜) → 위와 같음 |
| 주소 찾기 | GET | /api/catalog/address?q=필동로 | → `[{label:"서울 중구 필동로1길 30 (동국대학교)", jibun, region:"서울 중구", dong:"필동", lat, lng}]`. 카카오 키가 없으면 503 → 적은 그대로 쓰기 |

- `retryMinutes`: 0(안 함)·5·10·30. 정하면 평소에도 안부전화를 안 받으시면 그 시간 뒤 한 번 더 건다 (정하기 전엔 특보 날 집중 확인 가구만)
- `contactOrder`: 가족이 한 번씩 모두 · `handoffMinutes`: 3·5·10·15. 지금은 저장·표시만 하고, 연락 사다리 순서에는 아직 안 쓴다

- 약 이름은 앱이 약 봉투 사진(카메라·갤러리·파일)에서 **폰 안에서** 읽어 채운다 (ML Kit 한국어 OCR). 사진은 서버로 보내지 않고, 고른 약 이름만 저장한다.
- 찾기 목록은 `resources/catalog/*.json` (지병은 KCD-8 코드). 이름 앞부분 일치 > 이름 포함 > 흔히 부르는 이름·코드 포함 순서. `q`가 비면 앞에서부터.

### 2-1. 위치 공유 (부모님이 켜고, 보여 줄 자녀를 고른다)

| 화면 | 메서드 | 경로 | 본문 |
| --- | --- | --- | --- |
| 동의 보기 | GET | /api/senior/{seniorId}/location-share (자녀도 /api/guardian/parents/{seniorId}/location-share) | → `{"on":true,"family":[{"id":101,"name":"김민지","relation":"딸","canSee":true}],"updatedAt":…}` |
| 동의·보여 줄 자녀 저장 (부모님만) | PUT | /api/senior/{seniorId}/location-share | `{"on":true,"viewers":[101,103]}` · `viewers` 생략: 처음 켜면 자녀 모두, 켜져 있으면 그대로 |
| 위치 보내기 (부모님 앱) | POST | /api/senior/{seniorId}/location | `{"lat":37.56,"lng":126.99,"accuracy":15}` · 꺼져 있으면 400 |
| 지도 (자녀 앱) | GET | /api/guardian/parents/{seniorId}/location?guardianId=101 | → `{"shared","visible","message","homeLat","homeLng","last","trail":[{lat,lng,accuracy,at,source}],"viewerNames"}` |

- 기본은 꺼짐. 끄면 쌓인 위치를 지운다. 위치는 24시간·500개까지만 둔다 (`location/LocationService`).
- 고르지 않은 자녀는 `visible:false` + 이유(`message`)만 받고 위치는 빈 목록.
- 부모님 앱은 공유가 켜져 있고 휴대폰 권한이 있을 때만, 앱을 켜 둔 동안 1분마다 보낸다 (백그라운드 위치는 쓰지 않음).
- 시연 가구는 공유 켜짐(자녀 모두) + 오늘 지어낸 동선(`source:"예시"`)으로 시작한다.
- 에이전트용 (서버 안): 예방 `LocationService.trailIfShared(seniorId)` — 동의했을 때만 최근 동선 · 중재 `LocationService.viewers(seniorId)` — 위치·수색 브리핑을 받을 자녀 id.

### 3. 보험 등록 (평소 한 번)

| 화면 | 메서드 | 경로 | 본문 → 응답 |
| --- | --- | --- | --- |
| 보험 캡처 올리기 | POST | /api/senior/{seniorId}/insurance/images · /api/guardian/parents/{seniorId}/insurance/images | multipart `images` (보장내용 스크롤 캡처 1~10장, 한 장 15MB·합계 20MB) → `[Policy]` (Gemini가 읽어 바로 등록, 수십 초 걸릴 수 있음) |
| 시연용 보험 등록 | POST | /api/senior/{seniorId}/insurance/demo · /api/guardian/parents/{seniorId}/insurance/demo | 본문 없음 → `[Policy]` (키가 없거나 실제 보험을 안 쓸 때) |
| 등록된 보험 | GET | /api/guardian/parents/{seniorId}/insurance · /api/senior/{seniorId}/insurance | → `[Policy]` |

- 캡처 읽기: Gemini가 보험사·상품명·기간·담보(이름·금액·일당/1회/비율)를 읽고, 코드가 담보 태그(간병인 일당·요양병원 제외 등)와 실손 세대(가입일 기준)를 정한다. 보험 동의가 없으면 400, 키가 없으면 400 "시연용 보험 넣기를 써 주세요".
- 개인정보: 이름·주민번호·증권번호는 읽지 말라고 하고, 주민번호·긴 번호 모양이 섞인 줄은 코드가 버린다. 캡처 이미지는 저장하지 않는다.

```json
// Policy
{"policyId": 1,
 "insurer": "삼성화재",
 "product": "무배당 삼성화재 다이렉트 실손의료비보험",
 "version": "2207.2",                 // 상품명 괄호 안 판매 버전 → 약관 버전 매칭
 "kind": "SILSON",                    // SILSON 실손 · FIXED 정액(진단비·수술비·일당)
 "silsonGeneration": 4,               // 실손만. 가입 시기로 판단
 "period": {"from": "2023-02-06", "to": "2028-02-06"},
 "active": true,
 "coverageCount": 79,                 // 증권에 있는 담보 수 (coverages 에는 읽은 것만)
 "coverages": [                       // 정액형만. 캡처에서 읽은 그대로
   {"name": "질병 입원 간병인 사용일당(1일이상)(요양병원 제외)", "amount": 20000, "unit": "DAY"},
   {"name": "질병 입원 수술비Ⅳ(당일입원 제외)(백내장, 대장양성종양 제외)", "amount": 200000, "unit": "ONCE"}],
 "source": "캡처 2026-12-16"}
```

- 이름·주민번호·증권번호는 저장하지 않는다. 담보 이름에서 뜻(간병인 일당·요양병원 제외 등)은 서버 코드가 읽는다.

### 4. 사고 열기

| 누가 | 메서드 | 경로 | 본문 → 응답 |
| --- | --- | --- | --- |
| 자녀 '사고 났어요' | POST | /api/guardian/parents/{seniorId}/incidents | `{"guardianId":101,"type":"FRACTURE","note":"이웃이 계단에서 넘어지셨다고 연락","hospital":"국립중앙의료원"}` → Incident |
| 부모님 '도와주세요' | POST | /api/senior/{seniorId}/sos | (기존 그대로) → 사고 건이 `ACUTE`로 열림. 자녀가 종류를 바꿀 수 있음 |
| 종류 바꾸기 | PUT | /api/guardian/incidents/{incidentId}/type | `{"guardianId":101,"type":"FRACTURE","note":"…","hospital":"…"}` (`note`·`hospital`은 없어도 됨) |
| 진행 중인 사고 | GET | /api/guardian/parents/{seniorId}/incident | 없으면 204 |

- `hospital`은 비워도 된다 (첫 칸에서 가까운 응급실을 찾음).
- `type`을 비우면 `note`에서 종류를 읽는다 (키워드 규칙 → 못 고르면 Gemini → 그래도 모르면 `ACUTE`). 버튼으로 고른 `type`이 있으면 그게 우선.
- 종류를 바꾸면 새 플레이북으로 처음부터 다시 돈다 (`incidentId`는 그대로).
- 이미 열린 사고가 있으면 409 `{"error":"진행 중인 사고가 있습니다","incidentId":7}`.
- 심리고립의 첫 칸은 연락 사다리: `first.items[].state` = `DONE` 완료 · `NOW` 지금 · `NEXT` 대기 · `SKIPPED` 필요 없음. 2단계는 어머님 집에서 가장 가까운 주민센터(한파쉼터 목록에서 찾음).
- 연락 사다리 맨 앞(`items[0]`)은 `0단계 · 다른 생존 신호 확인 (예방 에이전트)`(`state: DONE`): 부모님 앱 '괜찮아요'·'외출해요', 위치 공유 갱신, 말벗 봄이 대화, 받은 안부전화 중 `INCIDENT_SIGNAL_HOURS`(기본 3시간) 안에 온 것 (무엇이 언제 왔는지만). 그래서 1·2·3단계는 `items[1..3]`
- 안부전화 무응답이라도 그 시간 안에 다른 생존 신호가 있으면 심리고립 사고는 열지 않는다 (무응답 확인 건의 기록에 "다른 생존 신호 있음 (…) → 심리고립 대응은 열지 않고 자녀 확인과 다음 안부전화로"). 신호가 없을 때만 연다
- 심리고립은 사람이 열지 않는다: AI 안부전화를 받지 않으면 서버가 `ISOLATION`으로 연다 (`openedBy: "AI 안부전화"`). 이미 열린 사고가 있으면 그대로 둔다.
- **안부전화 에이전트**: 안부전화를 받으시면 부모님이 하신 말만 읽어 위험 신호와 필요한 사고 대응(계획서 5대 사고)을 분별한다. 응급(급성통증 `ACUTE`·낙상 `FRACTURE`·길 잃음 `MISSING`)이면 사람이 누르기 전에 그 종류로 열고, 기억 혼동(`COGNITIVE`)·외로움·위기(`ISOLATION`)는 진료 권함 단계(URGENT)에서 연다 (`openedBy: "안부전화 에이전트"`, 가족이 종류를 바꿀 수 있음). 판정은 코드 규칙(`RedFlagRules`), Gemini는 목록에 있는 단서와 근거 구절만. 이미 열린 사고가 있으면 새로 열지 않고 `warning`만 붙인다. 말벗 봄이 대화(`POST /api/senior/{id}/buddy`)에서 부모님이 쓴 말도 같은 판정을 거친다 (`warning.via: "말벗 봄이 대화"`, 응급이면 봄이 답이 "지금 바로 119"이고 `emergency: true`).
  - 판정은 코드 규칙(`RedFlagRules`)만 한다. 뇌출혈 전조(두통·어지럼 / 구토·메스꺼움 / 뒷목 세 묶음이 다 있으면 응급, 둘이면 진료 권함) · 뇌졸중(말 어눌·한쪽 힘 빠짐·얼굴 처짐 중 하나면 응급) · 심장(가슴 통증 + 식은땀이나 숨참이면 응급, 가슴 통증만이면 진료 권함). 아니라고 한 말("어지럽진 않아", "안 토했어")은 세지 않는다.
  - Gemini는 사투리·돌려 말한 증상을 **근거 구절과 함께** 보탤 수만 있다 (`callSummary` 동의 시, 숫자는 가려서 보냄). 근거가 실제 말에 없거나 목록에 없는 증상이면 버린다. 키가 없으면 낱말 규칙만으로 같은 판정.
  - 진료 권함·살펴봄은 사고를 열지 않고 가족 기록(확인 건 타임라인)에 '살펴볼 점'으로 남긴다. 119 신고는 사람이 한다.

### 5. 사고 화면 (자녀 앱)

| 화면 | 메서드 | 경로 | 설명 |
| --- | --- | --- | --- |
| 사고 화면 | GET | /api/guardian/incidents/{incidentId} | → Incident (자녀용, 돈 포함). 안부전화 에이전트가 경고를 달았으면 `warning` (아래) |
| 실시간 갱신 | GET | /api/incidents/{incidentId}/stream | SSE. `change` (`{"incidentId":7,"seniorId":1}`) 오면 다시 읽기. 앱은 2초 폴링으로 대신해도 됨 |
| 첫 칸에서 고르기 | POST | /api/guardian/incidents/{incidentId}/first/choose | `{"guardianId":101,"name":"국립중앙의료원"}` (입원형이면 `hospital`이 됨) |
| 찾았어요 (실종만) | POST | /api/guardian/incidents/{incidentId}/found | `{"guardianId":101,"hurt":false}` → 예방 에이전트가 돈다 |
| 가족 피드에 남기기 | POST | /api/guardian/incidents/{incidentId}/messages | `{"guardianId":101,"text":"토요일 간병은 제가 맡을게요"}` → `timeline`에 들어감 |
| 검진 예약했어요 (인지장애만) | POST | /api/guardian/incidents/{incidentId}/booked | `{"guardianId":102,"date":"2026-12-21"}` → 첫 칸에서 치매안심센터를 `first/choose`로 먼저 고른 뒤 (119·치매상담콜센터를 고르면 "바로 전화할게요"만 남고 검진 예약은 아님). 마감에 '치매 선별검사 모시고 가기'가 생김 |
| 연락됐어요 (심리고립만) | POST | /api/guardian/incidents/{incidentId}/reached | `{"guardianId":102,"cause":"PHONE"}` → 연락 사다리 멈춤 (`first.chosen` = "연락됨"). `cause`(없어도 됨): `PHONE` 휴대폰 문제 · `OUTING` 외출 · `SLEEP` 주무심 · `OTHER` 기타 → 예방 에이전트 줄이 "이번엔 휴대폰 문제였어요 · 보조 연락처…"처럼 다음에 할 일로 바뀌고 가족 피드에 이유가 남음 |
| 마무리 | POST | /api/guardian/incidents/{incidentId}/close | `{"guardianId":101}` → `CLOSED` |

```json
// Incident (자녀용)
{"incidentId": 7, "seniorId": 1, "seniorName": "김순자 어머님",
 "type": "FRACTURE", "typeLabel": "외상골절", "admitted": true,
 "stage": "PLANNING",     // FIRST(첫 칸) · PLANNING(에이전트 실행) · DECIDING(자녀 결정 대기) · CARE(입원 중) · DISCHARGE(퇴원 준비) · CLOSED
 "running": true,          // 에이전트가 도는 중
 "openedAt": "2026-12-18T21:03:00", "openedBy": "김민지",   // 부모님 SOS 면 "부모님 앱"
 "note": "이웃이 계단에서 넘어지셨다고 연락", "hospital": null, "dischargeDate": null,
 "first": {"title": "구급대가 갈 병원을 골라 주세요", "chosen": null, "items": [
   {"name": "국립중앙의료원", "detail": "응급실 병상 4 · 2.1km", "lat": 37.567, "lng": 127.005,
    "source": {"label": "응급의료포털 실시간 병상", "at": "2026-12-18T21:02:00"}}]},
 "agents": [
   {"agent": "COST", "label": "비용", "state": "DONE",       // WAITING · RUNNING · DONE · SKIPPED · FAILED(그 에이전트만 실패, 나머지는 계속)
    "headline": "보험에서 하루 2만원 간병 일당 · 실손 4세대",
    "findings": [{"text": "질병 입원 간병인 사용일당 (요양병원 제외) 1일 20,000원",
                  "source": {"label": "보험 캡처 · 삼성화재 약관 2306", "at": null}}]}],
 "medCard": "드시는 약: 아모디핀, 메트포르민, 아스피린. 아스피린은 피를 잘 멎지 않게 하는 약이라 가장 먼저 말해 주세요.",   // health 동의가 있을 때만. 급성통증·골절·인지장애는 첫 칸에서 바로 만든다 (erMedNote, DUR 병용금기 포함)
 "family": [{"id": 101, "name": "김민지", "relation": "딸", "lives": "서울 중구"}],
 "roles": [RoleCard],
 "decisions": [DecisionCard],
 "deadlines": [{"title": "실손 보험금 청구", "due": "2029-12-18", "owner": 102, "ownerName": "김민수", "done": false,
                "source": {"label": "상법 보험금 청구 3년", "at": null}}],
 "money": Money,           // 자녀용에만 있음
 "timeline": [{"at": "2026-12-18T21:03:10", "who": "COST", "text": "담보 81개 중 5개 해당"}]}
```

**역할 카드** (중재 에이전트가 만든다)

| 버튼 | 메서드 | 경로 | 본문 |
| --- | --- | --- | --- |
| 제가 할게요 | POST | /api/guardian/incidents/{incidentId}/roles/{roleId}/accept | `{"guardianId":102}` |
| 못 해요 | POST | /api/guardian/incidents/{incidentId}/roles/{roleId}/decline | `{"guardianId":102,"reason":"출장"}` |
| 했어요 | POST | /api/guardian/incidents/{incidentId}/roles/{roleId}/done | `{"guardianId":102}` |

```json
// RoleCard
{"roleId": 3, "title": "병원 가서 입원 수속", "detail": "신분증·복용약 목록 챙기기",
 "due": "2026-12-18T23:00:00", "suggested": 101, "suggestedName": "김민지",   // 에이전트 추천 (가까운 사람 등), 강제 아님
 "assignee": null, "assigneeName": null, "state": "OPEN",                    // OPEN · ACCEPTED · DONE
 "declined": [], "note": null}                      // 못 해요 한 사람 · 중재의 다시 제안 문장
```

- 다른 자녀가 이미 수락한 카드는 400 "OO 님이 맡았습니다".
- '못 해요'면 중재 에이전트가 맡은 일이 적은 다른 자녀에게 다시 제안한다 (`suggested`·`note`가 바뀜). 그 자녀에게 제안돼 있던 다른 일은 못 한다고 한 사람에게 제안한다 (맞바꾸기). 모두 못 하면 유료 동행 서비스를 제안.
- 역할 추천: 부모님 집에서 가장 가까운 자녀가 현장 일, 가장 먼 자녀가 서류·연락.
- **중재 AI 판단**: Gemini 키가 있으면 '못 해요'의 `reason`(사정)을 읽고 Gemini가 누구에게 다시 맡길지 고른다. 규칙 제안이 먼저 바로 나가고, 1~5초 뒤 AI 판단으로 `suggested`·`note`가 바뀐다 (그동안 중재 레인 `RUNNING`). Gemini에는 이름 대신 G1·R1로 보내고, 고른 답은 코드가 검사한다 (못 한다고 한 사람·이미 맡은 일·모르는 사람·없던 숫자면 버림). 앱은 `reason`을 꼭 받아서 보내야 이 장면이 산다.

**결정 카드** (에이전트 결과가 부딪히거나 가족이 골라야 할 때)

| 버튼 | 메서드 | 경로 | 본문 |
| --- | --- | --- | --- |
| A안 / B안 고르기 | POST | /api/guardian/incidents/{incidentId}/decisions/{decisionId}/vote | `{"guardianId":101,"option":"A"}` |

```json
// DecisionCard
{"decisionId": 1, "question": "퇴원 후 어디서 회복하실까요?",
 "why": "치료회복은 요양병원을 권하지만, 간병인 일당 담보가 요양병원 제외라 비용이 달라집니다",
 "options": [
   {"key": "A", "title": "요양병원 4주", "burden": 2480000, "burdenLabel": "실부담 약 248만원",
    "notes": ["간병인 일당 보장 안 됨"], "sources": [{"label": "삼성화재 약관 2306 간병인 사용일당", "at": null}]},
   {"key": "B", "title": "집 + 간병인 2주 + 방문요양", "burden": 960000, "burdenLabel": "실부담 약 96만원",
    "notes": ["장기요양 등급 신청 필요"], "sources": []}],
 "votes": {"101": "B"},              // 투표한 사람만
 "state": "OPEN", "decided": null}   // 모두 같은 안을 고르면 DECIDED
```

**퇴원 통보** → 다섯 에이전트가 다시 계획

| 버튼 | 메서드 | 경로 | 본문 |
| --- | --- | --- | --- |
| 퇴원 통보 받았어요 | POST | /api/guardian/incidents/{incidentId}/discharge | `{"guardianId":101,"date":"2026-12-22"}` |

`warning` (안부전화 에이전트, 없으면 null):

```json
{"level": "EMERGENCY", "title": "뇌졸중·뇌출혈 의심 신호",
 "signs": ["어지러움", "구토", "뒷목 뻐근함"], "quotes": ["어지럽", "토했", "뒷목이 너무 뻐근"],
 "action": "지금 바로 119 · 혼자 운전해서 가지 않기 · 가족에게 함께 알림", "note": "진단이 아니라 경고예요",
 "source": "위험 신호 규칙 · 지주막하 출혈 증상 (서울대학교병원 의학정보·MSD 매뉴얼)", "via": "AI 안부전화",
 "at": "2026-12-17T09:02:10", "aiSigns": []}   // aiSigns: Gemini가 근거와 함께 보탠 증상 코드 · via: "AI 안부전화" 또는 "말벗 봄이 대화"
```

`rehab` (퇴원 통보 뒤 치료·회복 에이전트가 채움, 그 전엔 null):

```json
{"chosen": "집 + 외래 재활",            // 결정 카드에서 가족이 고른 장소. 고르기 전엔 null
 "places": [                             // FirstItem 모양. detail = 종류 · 구 · 거리
   {"name": "청담병원", "detail": "회복기 재활의료기관 · 강남구 · 5.0km", "lat": 37.52072, "lng": 127.04561, "tel": "02-2104-2000",
    "source": {"label": "보건복지부 제3기 재활의료기관 지정 (2026.3~2029.2) · 위치 카카오 지도"}},
   {"name": "국립중앙의료원", "detail": "가정간호 · 중구 · 1.5km", "...": "..."},
   {"name": "나무방문간호센터", "detail": "방문간호 · 중구 · 1.7km", "...": "..."}],
 "roadmap": ["1~4주 · 청담병원 외래 재활 · 가족 동행 (차로 21분)", "집에서 · 국립중앙의료원 (가정간호) · 나무방문간호센터 (방문간호)",
             "퇴원 뒤 14일 안 · 주민센터 통합돌봄 상담 (퇴원 환자 돌봄 연결)", "5~12주 · AI 안부전화로 걷기·식사·약 경과 확인"]}
```

- 기관: 복지부 지정 회복기 재활의료기관 가까운 2곳 + 재택의료·가정간호 1곳 + 방문간호 1곳 (`static/data/rehab.json`, `data-tools/build_rehab.py`)
- 고르기 전 `roadmap`은 두 길을 함께, 가족이 결정 카드에서 고르면 그 길로 다시 짜고 타임라인에 "재활 일정을 짰어요 · …" (치료·회복)
- 관제(`/api/ops/incidents`)에는 `places`만 가고 `chosen`·`roadmap`은 비운다 (가족이 정한 일)

`trace` (에이전트 생각 흐름, 사고 화면·관제에 같이 옴, 시각 순, 최근 120줄, 저장하지 않음):
`[{at, who, kind, text}]` · kind: `HEARD` 들은 말(단서 수·AI 보탬·코드 판정) · `START` 시작 이유 · `PLAN` 플레이북 계획 · `CALL` 에이전트 호출(누구 결과를 받아) · `TOOL` 도구 ← 데이터 출처 · 건수 · ms · `DONE` 끝 · `SKIP` 건너뜀 · `HANDOFF` 넘겨줌.
증상·금액·이름은 넣지 않는다 (비용 에이전트 끝은 "금액은 가족에게만"). 총괄 줄의 `who`는 `총괄 (플레이북 · 코드)`다 (순서는 AI가 아니라 플레이북이 정한다).

### 5-0. 종합 에이전트 (`orchestrator`, 사고 화면·관제에 같이 옴)

`{label:"종합", headline, trigger, playbook, steps:[{id, agent, agentLabel, when, whenLabel, needs:[stepId], state}], handoffs:[{from, fromLabel, to, toLabel, what}], events:["20:57 퇴원 통보가 오면 → 급성통증 4단계 계획 · …"]}`

- `trigger`: 사고 종류를 무엇으로 정했는지 (부모님 '도와주세요' · 안부전화 무응답 · 안부전화 에이전트의 응급 위험 신호 · 자녀가 고른 입구 · 메모를 낱말 규칙/AI로 분류)
- `steps`: 플레이북의 단계와 지금 상태 (`WAITING`·`RUNNING`·`DONE`·`SKIPPED`·`FAILED`). `needs`가 있는 단계는 그 단계 결과를 받아 움직인다
- `handoffs`: 누구 결과가 누구 입력이 되는지 (예: 행정 → 비용 · 지원 제도·산정특례) · 예방 → 치료·회복 · 감지한 위험 신호와 사고 종류
- `events`: 다시 짠 기록 (퇴원 통보, 찾았어요, 종류 바꿈, 역할 거절 → 중재 다시) + 사람 없이 에이전트가 다시 짠 기록:
  - 실종에서 '찾았어요(다치심)' → 중재 에이전트가 `HURT` → 치료·회복(응급실·약 카드)·비용·행정(간병 길)·중재(역할 '병원 가서 입원 수속')가 종류를 바꾸지 않아도 다시 돈다 (`money`도 생김)
  - 회복 기록 '아파요'가 어제·오늘 이어짐 → 예방 에이전트가 `PAIN` → 치료·회복(외래 앞당기기·응급 신호·약 점검)·중재(역할 '외래 진료 앞당겨 모시고 가기')
  - 심리고립·인지장애·실종 대응 중에 안부전화·봄이 대화에서 응급 신호 → 예방 에이전트가 급성통증(또는 외상골절)으로 바꿔 처음부터 다시 짠다. 사고 번호와 앞의 기록·생각 흐름은 그대로, 가족이 되돌릴 수 있다
  - 판정은 늘 코드 규칙이고, 바뀐 이유는 `events`와 `trace`(`HANDOFF`)에 남는다

### 5-0-1. 지원 제도의 출처 (한국사회보장정보원)

행정 에이전트의 지원 제도(`rules/support.yml`)는 `welfare:`에 복지로 서비스 ID가 있으면 출처가 `복지로 · 한국사회보장정보원 중앙부처복지서비스 · 긴급돌봄 지원사업 (WLF00005442)`처럼 붙는다. 서비스 목록과 원문(지원 대상·선정 기준·신청 방법)은 `static/data/welfare.json` (`data-tools/build_welfare.py`가 중앙부처복지서비스 API에서 받음. 상세 API는 하루 요청 수가 작아 못 받은 서비스는 목록 요약만 두고, 다시 돌리면 채운다). 새로 이은 제도: 긴급돌봄 지원사업·가사·간병 방문 지원(입원·퇴원), 노인 무릎인공관절 수술 지원(골절), 독거노인·장애인 응급안전안심서비스(심리고립·인지장애).

- 간병 길 (`caregiverPlan`, 골절·급성통증 행정 단계, 계획서 사례 ③): 행정 줄에 `① 간호·간병통합서비스 병동 …` · `② 긴급돌봄 지원사업 …`(사회보장정보원 출처) · `③ 개인 간병인 요청 조건 초안 …` 세 줄. 이름·연락처는 넣지 않는다

### 5-0-2. 예방 에이전트의 도구 고르기 (`trace` kind `PICK`)

플레이북 단계의 `optional`(예: 골절 퇴원 뒤 `[homeHazards, durElderly, accidentSpots]`)은 Gemini가 상황(사고 종류·입원·가족이 정한 회복 장소·달·복용약 공유 여부·다른 에이전트 한 줄, 이름·주소·금액 없음)을 보고 고른다. 후보 밖 이름은 버리고, 키가 없거나 실패하면 전부 쓴다. 생각 흐름에 `PICK` 줄: "Gemini가 고름: 약 점검 (DUR) · 약을 드셔서", "이번엔 안 씀: 집 낙상 위험", 또는 "선택 도구 3개 모두 씀 (AI 선택 없음)".

### 5-0-3. 실종: 마지막 위치와 경찰 진행

- 실종 첫 칸 `first.items[0]`이 `마지막 위치 · 20분 전` (위치 공유에 동의하셨을 때만, `lat`·`lng` 있음, 출처 `위치 공유 (가족만)`). 관제(`/api/ops/incidents`)에는 이 칸을 빼고 보낸다
- 경찰 진행 남기기: `POST /api/guardian/incidents/{id}/police` `{"guardianId":101,"text":"중부경찰서에서 CCTV 확인 중이래요"}` → 진행 기록 "경찰 진행: …" + 다른 가족에게 푸시 "… · 실종 수색 소식". 관제 기록에는 가린다. 실종 사고만
- 112 신고 정보 한 장 (계획서 표 8 ④ 행정, 가족만): `GET /api/guardian/incidents/{id}/missing-sheet?guardianId=101` → `{lines:[{label, value, blank, key}], blanks, sms, fingerprint, fingerprintNote, amber:{issued, text, at, demo}, example, note}`. 이름·치매 여부·드시는 약(건강 동의 때만)·마지막 위치(위치 공유 때만)는 코드가 채우고, `key`가 있는 칸(clothes 오늘 옷차림 · height 키·체격 · features 생김새 특징 · places 자주 가시던 곳)만 가족이 채운다. `sms`는 112 문자에 붙일 문장(앱은 복사만, 보내지 않음). 실종 사고만
- 칸 채우기: `POST /api/guardian/incidents/{id}/missing-sheet` `{"guardianId":101,"clothes":"회색 패딩, 검은 바지","fingerprint":true}` → 보낸 칸만 바뀜. 키·특징·자주 가던 곳·지문 사전등록은 부모님마다 저장(다음 사고에도), 옷차림은 이번 사고만. 진행 기록 "실종 신고 정보에 ...을 적었어요"
- 실종경보 발령 확인: 행정 에이전트(`missingSheet` 도구)가 사고를 열 때 안전Dream 서울 치매 어르신 경보 건수를 기준으로 두고, 3분마다 늘었는지 본다(건수만, 다른 실종자 정보는 읽지 않음). 늘면 진행 기록 "실종경보 확인 · ..." + 가족 모두 푸시 "... · 실종경보 확인". DEMO_MODE 에서는 보지 않는다
- 시연: `POST /api/ops/demo/amber` → 찾는 중인 실종 사고에 "(시연) 실종경보" 한 번 → `{sent: 건수}`
- 실종 수색 현황판 (중재, 가족만): `GET /api/guardian/incidents/{id}/search?guardianId=` → 어머님 마지막 위치(보기 허락한 자녀만), 가족 위치·역할, 찾아볼 곳(집 주변 + 자주 가시던 곳), 최근 브리핑
- `POST .../search/me` `{guardianId, sharing, lat, lng}` 내 위치 공유하며 찾기 (찾거나 닫히면 서버가 지움) · `POST .../search/check` `{guardianId, place}` 여기 찾아봤어요 (300m 안이면 현장 확인) → 중재 에이전트가 수색 현황 브리핑을 가족 모두에게. 관제에는 "수색 브리핑 N번째 · 수색 중 N명 · 찾아본 곳 a/b"만
- 시연: `POST /api/ops/demo/search-move` → 처음엔 형제 모두 위치 공유 시작, 누를 때마다 한 명이 한 곳에 가서 찾아봄
- 실종 뒤 마음 체크 (치료·회복): 찾으면 2주 동안 말벗 봄이가 하루 한 번 평소 안부 질문(잠·식사·기분, 그날 일은 묻지 않음) → 말벗 응답의 `quick` 에 답 버튼 3개. 최근 답 중 힘든 날 2일이면 (안부 요약 동의 시) 가족 푸시 + 사고 기록 "마음 체크 · …상담 연결을 권해요" (관제에는 안 감). 동의가 없으면 봄이가 어르신께 직접 권함
- `GET /api/guardian/incidents/{id}/custom-care` → `{stage(PREP·APPLYING·SENT·SURVEY·SELECTED·VISIT·USING), eligibility[], office, officeKm, provider, providerTel, assignee, assigneeName, applyDate, visitDate, steps[{title, detail, state}], note}` · 심리고립 행정 (노인맞춤돌봄)
- `POST /api/guardian/incidents/{id}/custom-care/apply` body `{guardianId, assignee?}` → 누가 주민센터에 갈지 (다음 평일, 마감에 올라감) · `POST .../custom-care/applied` body `{guardianId}` → 신청했어요 · 시연: `POST /api/ops/demo/custom-care-next` (단계 넘기기, 선정되면 봄이가 어머님께 첫 방문 날짜를 알림)
- `GET /api/guardian/incidents/{id}/support` → `{income(BASIC·PENSION·NONE·UNKNOWN·null), question, options[], programs[{id, name, what, verdict(CAN·CHECK·NO), verdictText, amount, where, source}], local[{name, org, tel, source}], askAtOffice[], note}` · 심리고립 비용 (화면에 '고독사·고립'은 쓰지 않음, 원래 사업 이름은 source에만) · `POST .../support/answer` body `{guardianId, answer}` (기초생활수급 · 기초연금만 · 둘 다 아니에요 · 잘 몰라요) → 비용 칸도 다시 씀. custom-care 응답의 `askAlso[]`는 주민센터에서 같이 물어볼 지원
- `GET /api/guardian/incidents/{id}/social` → `{stage(ASKED·OFFERED·LATER·WANTS·ASKING·FOUND·JOINED·null), like, label, place{name, kind, addr, tel, km, kinds[], programs[]}, nearby[], assignee, assigneeName, program, callScript, steps[{title, detail, state}], note}` · 심리고립 치료·회복 (복지관 맞춤 연결). 봄이가 어머님께 "요즘 뭐 하실 때 제일 즐거우세요?"를 여쭤보고 가까운 복지관을 권한다. `like`·`place`는 어머님이 "좋아요"를 누른 뒤에만, 그 전엔 `nearby`(복지관 2 + 경로당 1) · `POST .../social/take` body `{guardianId}` → 제가 물어볼게요 · `POST .../social/found` body `{guardianId, program}` → 첫 방문 같이 가기 마감 + 봄이가 어머님께 알림 · `POST .../social/joined` body `{guardianId}` · 시연: `POST /api/ops/demo/social-ask` (오늘 다시 여쭤보게)
- `GET /api/guardian/parents/{seniorId}/watch` → `{seniorId, dong{gu, dong, alone, solo65, iso65, isoShare, topPct, level(HIGH·MID·LOW), text}, quietHours, limitHours, crisis[], watch, reasons[], message, sentAt}` · 심리고립 예방 (안부 주의). 생활 신호(봄이 대화·안부전화 통화·괜찮아요·위치 공유)가 마지막으로 온 뒤 `limitHours`가 지나면 사고를 열기 전에 가족 푸시 (하루 한 번, 한 시간마다 확인). 기준 72시간, 동네 위험 HIGH(65세+ 1인가구 중 외출·소통 모두 적은 비율 서울 상위 30%) −24, 위기정보(시연 모의) −24, 최소 24 · 관제: `GET /api/ops/isolation-watch` (이름 없이 동·단계) · 시연: `POST /api/ops/demo/isolation-watch` body `{hours?}` (기본 73) · 사고 뒤 예방 칸 도구 `isolationWatch`

### 5-0-4. 계획서 표 8 빈칸 채움

- ① 인지장애 비용 (`cost_dementia`, 입원 안 했을 때): 선별검사 0원 · 진단·감별검사비 지원 최대 15만원 · 치료관리비 월 3만원 → 1년 최대 36만원 (규칙표 한도를 코드가 더함, 실부담은 지어내지 않음)
- ① 인지장애 중재 (`shareGuide`): 돌발 행동 대처 카드를 형제 모두에게 (중재 줄은 가족 모두에게 푸시). 중재 줄 `findings`에 "대처 카드 · 공격적인 말·행동 · …", "대처 카드 · 환각·의심 (누가 훔쳐 갔다) · …", 집 밖으로 나가려 하실 때, 같은 질문 되풀이, 가족 마음 5줄. 앱 인지장애 사고 화면에 펼침 카드로
- ④ 실종 치료·회복 (`care_found`, 찾은 뒤): 가까운 정신건강 기관·치매안심센터 상담 연결
- ⑤ 심리고립 비용 (`voucherGuide`): 노인맞춤돌봄·응급안전안심·에너지바우처·노인일자리 (복지로 출처, 자격 확인 필요). 그래서 심리고립도 `COST` 줄이 `DONE`이 된다 (금액 계산은 없음, `money`는 비어 있음)
- ⑤ 심리고립 치료·회복 (`socialPrograms`): 같은 구의 고립가구 전담·안부확인·마음건강 프로그램 (통합돌봄 서비스 자원)
- ⑤ 심리고립 중재 (`hyodoPlan`): 효도 알림 켬 → 매일 19시 당번 푸시

### 5-0-5. 평소 범위와 이탈 감지 (예방, 규칙 · 예측 AI 아님)

- 위치 공유가 켜져 있을 때만. 날짜별로 '집에서 떨어진 거리(km)'만 7일 남기고 좌표는 24시간 뒤 지운다. 공유를 끄면 거리 기록도 지운다
- 평소 범위 = 지난 기록(오늘은 30분 전까지)의 거리 90% 지점 × 1.3, 최소 0.5km. 기록이 10개 안 되면 기본 1km이고 `basis`에 그렇다고 적는다. 시연 가구는 지어낸 6일 기록이라 `basis` 끝에 "· 시연 예시 기록"
- 판정: 밤(21~6시)에 범위 밖 → `HIGH` · 낮에 범위의 3배 밖 → `HIGH` · 범위 밖에서 3번 연속 멀어짐(0.2km 이상) → `WATCH`. 같은 단계는 30분에 한 번
- `HIGH`: 열린 사고가 없으면 예방 에이전트가 실종 대응을 연다 (`openedBy: "예방 에이전트 (위치)"`, 예방 줄에 "감지 경로 · 위치 공유 · …", "판정 · 규칙 … 예측 AI가 아님"). `WATCH`: 위치를 볼 수 있는 자녀에게만 푸시 "… · 평소 동선 벗어남". 둘 다 가구 기록에 "위치: …"
- 자녀 지도 `GET /api/guardian/parents/{seniorId}/location` 응답에 `usual: {km, basis, days, points}`
- 시연: `POST /api/ops/demo/wander?night=false` (0.3→0.7→1.0→1.3km, 가족 알림) · `?night=true` (0.3→0.7→0.9km, 실종 대응). 넣는 위치는 "예시" 동선

### 5-0-7. 인지장애 예방: 초조·환각 신호

안부전화·봄이 대화의 위험 신호 규칙에 `HALLUC`(환각·의심: "누가 집에 들어와", "벌레가 기어", "통장을 훔쳐 갔어", "돌아가신 …이 찾아왔어")과 `AGITATED`(초조·흥분: 안절부절, 밤새 서성, 소리 지름)를 더했다. 환각·의심은 하나만 있어도, 초조·흥분은 기억 혼동과 함께일 때 `URGENT · AGITATION · COGNITIVE` ("초조·환각 신호", 할 일: 맞서지 말고 안심시키기 · 갑자기 생겼으면 섬망일 수 있어 오늘 진료나 119 · 1899-9988). 평가 문장은 51개 (5대 사고 분별 21개)

### 5-0-8. 두뇌 체조 (인지장애 치료·회복)

| 화면 | 메서드 | 경로 | 본문 → 응답 |
| --- | --- | --- | --- |
| 부모님 오늘 문제 | GET | /api/senior/{seniorId}/brain | → `{date, questions:[{id:"day"/"calc"/"sort", kind, text, options:[3개]}], answered:{id:답}, correct:[id], done, note}` |
| 부모님 답하기 | POST | /api/senior/{seniorId}/brain | `{"questionId":"day","choice":"수요일"}` → `{correct, right, say:"맞았어요! 잘하셨어요", today}`. 같은 문제는 하루 한 번 |
| 자녀 점수 추세 | GET | /api/guardian/parents/{seniorId}/brain?days=7 | → `{days:[{date, score(0~3), example}], average, trend:"조금 떨어졌어요 (-0.7점)", flag:"…치매안심센터 선별검사(무료)를 권해요"/null, note}` |

- 문제는 날짜로 정해진다 (오늘 요일 · 100에서 7 빼기 계열 · 낱말 분류). 정답·채점은 코드, AI 채점 없음. 점수는 진단이 아니고, 앞 절반보다 뒤 절반 평균이 0.5점 넘게 떨어지면 검진을 권할 뿐
- 인지장애 치료·회복 줄(`brainPlan`)에 "두뇌 체조 하루 3문제" + 기록이 있으면 "최근 7일 N번 · 평균 x/3점 · 추세". 시연 가구는 지난 6일 예시 점수(3·3·2·3·2·2)

### 5-0-9. 집 낙상 위험 점검 (외상골절 예방)

| 화면 | 메서드 | 경로 | 본문 → 응답 |
| --- | --- | --- | --- |
| 점검표 보기 | GET | /api/guardian/parents/{seniorId}/home-check | → `{items:[{id, room, question, weight, fix, aid}], answers:{id:true/false}, score, level:"아직 안 함"/"낮음"/"주의"/"위험", fixes:[…], helpers:[…], summary, example, note}` |
| 답하기 | PUT | /api/guardian/parents/{seniorId}/home-check | `{"bath_bar":true,"night_light":false}` (바뀐 것만) → 위와 같음. 모르는 id 는 400 |

- 문항 8개 (욕실 손잡이·미끄럼 매트, 문턱, 야간등, 전선·깔개, 계단 난간, 침대에서 일어나기, 실내화). '그렇다'면 위험, 가중치 합이 점수 (0 낮음 · 1~4 주의 · 5 이상 위험)
- `helpers`: 위험 문항 중 복지용구로 살 수 있는 게 있으면 장기요양 복지용구 안내(등급 있으면 15%, 없으면 등급 신청 안내) + 같은 구 낙상예방·주거공간개선 기관 2곳 (통합돌봄 서비스 자원)
- 골절 퇴원 뒤 예방 줄(`homeHazards`)이 이 결과를 쓴다: "넘어지기 쉬운 곳 3곳 · 위험 점수 8 (위험) · 먼저 …", "고칠 곳 · …", "도와주는 곳 · …". 시연 가구는 예시 답(욕실 손잡이·매트 없음, 문턱 높음). 사진 분석은 하지 않는다

### 5-0-6. 외상골절 첫 칸: 수술실이 빈 응급실 먼저

골절(그리고 실종 뒤 다침)은 가까운 응급실 5곳을 보고 응급의료포털 실시간 값의 수술실(`hvoc`)이 빈 곳을 먼저, 그다음 거리순으로 3곳. `detail`: "응급실 병상 4 · 수술실 빈 곳 있음 · 입원실 7 · 2.1km · 차로 9분". 치료·회복 줄에 "수술실이 지금 빈 곳을 먼저 놓았어요 · 정형외과 수술이 되는지는 구급대·병원에 꼭 확인" (실시간 값은 수술 가능을 보장하지 않음). 급성통증은 그대로 가까운 순

### 5-1. 신청서 초안 (행정 에이전트)

| 화면 | 메서드 | 경로 | 본문 → 응답 |
| --- | --- | --- | --- |
| 신청서 초안 | GET | /api/guardian/incidents/{id}/forms | → `[{formId, title, office, how, deadline, fields:[{label, value, mine}], attachments:[…], reason, aiWritten, submittedBy, submittedAt, sentBy, sentAt, receipt, basis:[{text, source, link}]}]` |
| 냈어요 | POST | /api/guardian/incidents/{id}/forms/{formId}/submitted | `{"guardianId":101}` → 위와 같음 + 진행 기록에 "'긴급복지 의료지원' 신청서를 냈어요" |
| 맡기기 (대행 전송, 시연) | POST | /api/guardian/incidents/{id}/forms/{formId}/approve | `{"guardianId":102}` → 위와 같음 (`sentBy`·`sentAt`·`receipt:"시연-1218-3-1"`). 진행 기록에 "'…' 신청을 맡겼어요" + 행정 에이전트 "…앞으로 대신 보냈어요 · 접수번호 … (시연: 실제 기관에는 안 나가요)". 같은 신청서는 한 번만 (두 번째는 400) |
| 완료 보고서 | GET | /api/guardian/incidents/{id}/report?guardianId=101 | → `{incidentId, title:"김순자 어머님 · 외상골절 대응 보고서", createdAt, sections:[{agent, title, lines:[…]}], note}`. 감지(예방) → 병원·회복(치료·회복) → 지원 제도·신청 상태(행정) → 비용·분담(비용) → 역할·결정(중재) → 남은 일 → 재발 방지. 숫자는 코드 계산 그대로, 가족만 |

- 만드는 신청서 (`rules/forms.yml`): 간호·간병통합서비스 이용(입원, 병원에 냄) · 긴급돌봄 지원(입원·퇴원) · 긴급복지 의료지원(입원) · 재난적의료비·퇴원환자 단기 집중 돌봄(퇴원 날짜가 정해지면) · 장기요양 인정(등급이 없을 때) · 치매 진단·감별검사비(인지장애) · 노인맞춤돌봄(심리고립)
- 칸은 코드가 아는 값만 채운다. `mine:true` 칸(주민등록번호·연락처·계좌)은 서버에 없고 가족이 서류에 직접 적는다
- 신청 사유는 템플릿 → Gemini 가 있으면 '~습니다' 문체로 다듬음 (새 숫자·이름이 들어가면 버리고 템플릿). 사유에는 이름을 넣지 않는다
- `basis`(근거 인용 검색): 그 제도의 복지로 서비스 원문(지원 대상·선정 기준·신청 방법, `welfare.json`)에서 코드가 글자 단위 겹침으로 최대 2문단을 찾아 그대로 인용한다. 상세 원문을 아직 받지 못한 제도는 목록의 한 줄 요약만 인용한다. Gemini가 사유를 다듬을 때도 이 원문을 같이 보고, 원문에 없는 자격·금액은 쓰지 못하게 한다 (숫자 검사는 그대로)
- 장기요양 등급이 있으면(1~5등급·인지지원등급) 등급 신청서 대신 재가급여(방문요양·방문간호·복지용구) 이용 안내

### 6. 돈 (자녀 앱만)

| 화면 | 메서드 | 경로 | 본문 |
| --- | --- | --- | --- |
| 분담안 요청 | POST | /api/guardian/incidents/{incidentId}/money/split | `{"guardianId":101,"method":"CARE_WEIGHTED"}` (결정 카드로 회복 장소가 정해지면 중재 에이전트가 간병 반영 분담안을 먼저 낸다 · 그 전엔 요청해야 생김. `method` 기본 `CARE_WEIGHTED` 간병 반영 · `EQUAL` 균등) |
| 기여 기록 | POST | /api/guardian/incidents/{incidentId}/money/contributions | `{"guardianId":102,"kind":"CARE_DAY","days":2}` · `PAID` + `amount` · `VISIT` |
| 분담안 동의 | POST | /api/guardian/incidents/{incidentId}/money/split/agree | `{"guardianId":101}` (전원 동의해야 확정) |

```json
// Money
{"facts": {
   "estimate": 4200000,                 // 예상 총비용 (코드 계산)
   "items": [{"item": "수술·입원", "total": 1600000, "insurance": 1280000, "support": 0, "self": 320000}],   // 항목별: 총액 · 보험 · 지원 · 본인
   "insurance": [{"insurer": "삼성화재", "coverage": "질병 입원 간병인 사용일당(1일이상)(요양병원 제외)", "amount": 280000, "note": "20,000원 × 14일"}],
   "insuranceTotal": 2100000,
   "support": [{"id": "DISCHARGE_SHORT_CARE", "name": "퇴원환자 단기 집중 돌봄", "amount": 300000, "status": "신청 전", "timing": "퇴원 후 14일 이내", "source": {"label": "보건복지부", "at": null}}],
   "supportTotal": 300000,
   "net": 1800000},                     // 실부담 = 총비용 − 보험 − 지원
 "contributions": [{"guardianId": 102, "name": "김민수", "kind": "CARE_DAY", "days": 2, "amount": null, "worth": 300000}],  // 몸으로 한 일도 금액으로 (간병 하루 15만원)
 "split": null,                         // 요청하면 {"method":"CARE_WEIGHTED","plan":[{"guardianId":101,"name":"김민지","amount":750000}],"agreed":[101],"state":"PROPOSED","explain":"…"} · 전원 동의하면 AGREED
 "note": "숫자는 서버 코드가 계산하고, AI는 설명만 씁니다"}
```

- 분담 기준: 입원 실부담(`facts.net`) + 정해진 회복 장소 안의 실부담(`burden`). 회복 장소를 아직 안 정했으면 입원 실부담만. `explain` 앞에 기준을 적는다 ("입원 실부담 180만원 + 회복(…) 96만원 = 276만원 기준 · …").
- 간병 반영: (분담 기준 + 기여 금액 합)을 사람 수로 나눈 몫에서 본인 기여를 뺀다. 기여가 새로 기록되면 분담안을 다시 계산한다.
- 시연 기준 숫자: 예상 420만 − 보험 210만 − 지원 30만 = 실부담 180만. 민수 간병 2일(30만) 반영 → 75만 · 30만 · 75만.

### 7. 부모님 화면 (부모님 앱, 큰 글씨)

| 화면 | 메서드 | 경로 |
| --- | --- | --- |
| 지금 상황 | GET | /api/senior/{seniorId}/incident (없으면 204) |

```json
{"incidentId": 7, "typeLabel": "외상골절", "headline": "자녀들이 병원과 간병을 정리하고 있어요", "sub": "입원 1일째",
 "who": [{"name": "김민지", "doing": "병원 수속"}, {"name": "김민수", "doing": "보험 청구"}],
 "insurance": [{"text": "보험에서 약 210만원이 나와요", "docs": ["진료비 영수증", "진료비 세부내역서"]}],
 "moneyLine": "병원비는 자녀들이 정리했어요",
 "recovering": false,      // 퇴원 통보 뒤면 true → 부모님 앱이 '오늘 할 일' 화면을 보여 준다
 "alert": null}            // 안부전화 에이전트가 경고를 달았으면 "지금 바로 119에 전화하세요. AI 안부전화에서 걱정되는 말씀을 듣고 자녀들에게도 알렸어요"
```

- 보험금은 어머님 돈이라 어머님도 본다. 자녀끼리 나누는 금액·투표는 보내지 않는다.

### 7-1. 말벗 봄이 (부모님 앱 P07)

부모님이 먼저 말을 건다. 봄이는 AI 안부전화와 같은 '최근 이야기'(`buddy/ParentMemory`)를 보고 이어서 말한다.
자녀에게는 부모님이 '응, 전해 줘'를 누른 말만 간다. 넘어졌어·숨이 차 같은 말은 규칙(`AccidentRule`)으로 바로 '도와주세요'와 같은 흐름(사고 `ACUTE`)을 연다.
초조·혼란·고립 신호는 7일에 3번 이상이고 `callSummary` 동의가 있을 때만 '관찰'로 자녀에게 간다 (하신 말과 횟수만, 진단하지 않음).

| 화면 | 메서드 | 경로 | 바디 → 응답 |
|---|---|---|---|
| 대화창 열기 | GET | /api/senior/{seniorId}/buddy | → BuddyView (처음이면 봄이가 최근 통화로 먼저 말을 건다) |
| 말하기 | POST | /api/senior/{seniorId}/buddy | `{"text":"무릎이 쑤셔"}` → BuddyView |
| 응, 전해 줘 / 자녀에게 전할 말 | POST | /api/senior/{seniorId}/buddy/relay | 없음(봄이가 제안한 말) 또는 `{"text":"..."}` → BuddyView |
| 괜찮아 | POST | /api/senior/{seniorId}/buddy/decline | → BuddyView |
| 자녀 앱: 봄이가 전한 말 | GET | /api/guardian/parents/{seniorId}/buddy-notes | → `[{id, at, kind: 전할 말·관찰·긴급, text}]` 최신순 |

`BuddyView = {messages:[{who: BUDDY·PARENT, text, at}], quick:["응, 전해 줘","괜찮아"], pendingRelay, emergency}`

안부전화와 잇기: 봄이 대화에서 이어 물을 것(`followUp`)이 생기면, 다음 안부전화를 걸 때 한국AI통신 `CallContext.Instruction`으로 이 통화에만 붙인다 ("지난번에 무릎 쑤신다고 하셨는데 지금은 어떠세요?"). 통화사가 400을 주면 안내 없이 다시 건다.
Gemini: `GEMINI_BUDDY_MODEL`(기본 gemini-3.5-flash-lite, REST). 키가 없거나 `DEMO_MODE`·실패면 키워드 규칙과 정해진 문장으로 답한다. 대화·기록은 메모리에만 (서버를 끄면 사라짐).

### 8. 관제 대시보드 (구청 통합돌봄 담당자)

> **잠금**: 서버 `.env`에 `OPS_KEY`가 있으면 `/api/ops/**`, `/api/calls/**`, `/api/helper/**`, `POST /api/accounts/helpers`는 관제 키가 있어야 한다. 없으면 `401 {"error":"관제 키가 필요해요"}`.
> - 스크립트·curl: 헤더 `X-Ops-Key: <키>`
> - 대시보드: `POST /api/ops/login {"key":"…"}` → `ops` 쿠키(HttpOnly, 12시간, 키 대신 해시). 틀리면 401, 같은 주소에서 5번 틀리면 5분 동안 429. `POST /api/ops/logout`으로 지움
> - `OPS_KEY`가 비어 있으면 잠그지 않는다(개발용). `/api/ops/status`의 `opsLocked`로 확인
> - 앱이 쓰는 `/api/senior/**`, `/api/guardian/**`, `/api/catalog/**`는 이 잠금과 관계없다

| 메서드 | 경로 | 설명 |
| --- | --- | --- |
| GET | /api/ops/incidents | 사고 목록 (Incident 모양에서 `money`·`decisions`·`medCard`·`note`를 빼고, 비용 레인 내용과 금액·보험·약·알레르기가 든 문장은 "내용은 가족에게만 보여요"로 바꾼 것). `warning`은 `title: "AI 안부전화 응급 신호"`(진료 권함 단계면 "AI 안부전화 위험 신호")로 바꾸고 `signs`·`quotes`·`source`를 비움, 안부전화 에이전트 기록 줄도 증상 없이. 대시보드 '사고 대응' 화면이 쓴다 |
| GET | /api/ops/incidents/{incidentId}/agents | 에이전트 레인 + 단계별 기록 `steps: [{stepId, agent, result, start, end}]` (시연 화면용) |
| POST | /api/ops/demo/replay?scenario=fracture&speed=5&until=40 | 시연 재생: 사고 건을 지우고 `demo/{scenario}.json` 대본을 실제 API와 같은 호출로 차례대로 실행. `scenario` acute(발표 시연: AI 안부전화에서 '어지럽고 토했고 뒷목이 뻐근' → 안부전화 에이전트가 급성통증으로 엶) · fracture · missing, `speed` 대본 1초를 몇 배 빠르게(기본 5), `until` 그 초까지만(없으면 끝까지) |
| POST | /api/ops/demo/call | 시연: 실제 전화 없이 통화가 끝난 것처럼 부모님 말을 넣는다 `{"text":"머리가 어지럽고, 아침엔 토했어. 뒷목이 너무 뻐근하네."}` → `{seniorId, level, title, signs:[{code,label,quote}], aiHelped, incidentId}` (시연 가구). 자녀 앱 통화 기록(`GET /api/guardian/parents/{id}/calls`)에도 "시연 통화" 한 건으로 남는다 (횟수·1분 간격에는 넣지 않음) |
| GET | /api/ops/eval/redflag | 안부전화 위험 신호 평가: `resources/eval/redflag_eval.json` 문장을 규칙만 / 규칙+Gemini(키가 있을 때. 지어낸 문장이라 부모님 동의와 무관). 45문장 = 표준어 15·부정 5·사투리 10·5대 사고 분별 15(`group: "five"`, 등급과 사고 종류가 둘 다 맞아야 정답, `expected: "EMERGENCY·FRACTURE"` 모양)로 돌린 결과 `{aiUsed, groups:[{group,total,rulesOk,withAiOk}], rows:[…]}`. 사고는 열지 않음 |
| GET | /api/ops/status | 개발자용: `{"gemini":true,"demoMode":false,"call":true,"demoPhoneSet":true,"push":true,"pushDevices":2,"parentDevices":0,"geminiUse":{"calls":12,"cached":30,"polish":true}}` 키가 채워졌는지만 (값은 내보내지 않음), 푸시 받을 기기 수, Gemini 실제 요청 수·같은 질문이라 다시 안 보낸 수·결과 문장 다듬기 켜짐 (서버를 켠 뒤부터). 같은 프롬프트는 서버가 기억해 다시 보내지 않는다. `GEMINI_POLISH=false` 면 결과 문장 다듬기를 끈다 |
| POST | /api/ops/demo/hyodo | 시연: 효도 알림을 지금 보냄 (원래 매일 19시, `INCIDENT_HYODO_CRON`). 심리고립 대응 중인 가구마다 그날 당번 자녀(형제가 날마다 돌아가며)에게 "오늘은 ○○님이 안부 전화 드릴 차례예요" 푸시 → `{"sent":1}` |
| POST | /api/ops/incidents/{incidentId}/ladder/next | 시연: 심리고립 연락 사다리를 다음 단계로 (원래는 `INCIDENT_LADDER_MINUTES`(기본 10분)마다 저절로) |
| POST | /api/ops/incidents/reset | 사고 건을 모두 지우고 시연 가구 동의·보험을 처음 값으로 |

`/api/ops/stream`에도 같은 `change` 이벤트가 온다.

## 가족 연결 (가입)

DB(H2 파일, `backend/data/`)에 저장돼서 서버를 다시 켜도 남는다. 로그인은 위 '로그인과 권한'. 잘못된 값은 `400 {"error": "이유"}`.

| 앱 화면 | 메서드 | 경로 | 본문 → 응답 |
| --- | --- | --- | --- |
| 자녀 가입 | POST | /api/accounts/guardians | (PHONE 토큰) `{"name","phone"}` → `{guardianId, name, parents:[Parent]}`. 인증한 번호와 다르면 403. 같은 번호면 기존 계정 |
| 자녀 앱 다시 열 때 | GET | /api/accounts/guardians/{guardianId} | 위와 같음 |
| 부모님 연결 | POST | /api/accounts/guardians/{guardianId}/parents | `{"name":"김순자","title":"어머님","phone":"010-…","dong":"필동","address":"필동 2통","relation":"딸","careService":"NONE"}` → Parent |
| 형제 참여 | POST | /api/accounts/guardians/{guardianId}/join | `{"inviteCode":"LFP8N6","relation":"아들"}` → Parent |
| 부모님 앱 번호 네 자리 | POST | /api/accounts/seniors/link | `{"code":"3165"}` → `{seniorId, name, token}`. 이미 쓴 번호면 400 |
| 부모님 폰 바꿈 | POST | /api/accounts/guardians/{guardianId}/parents/{seniorId}/link-code | → Parent (새 `linkCode`, `linked:false`) |
| 부모님 등록 해제 | DELETE | /api/accounts/guardians/{guardianId}/parents/{seniorId} | → `{deleted}`. 그 부모님의 사고·동의·건강·보험·통화·말벗 기록과 부모님 폰 로그인을 모두 지움 |
| 탈퇴 | DELETE | /api/accounts/guardians/{guardianId} | → `{deleted}`. 계정·토큰·기기를 지움. 혼자 돌보던 부모님은 위처럼 모두 지우고, 형제가 있으면 연결만 끊음 |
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

> 이전 기획(v1 먼저봄) 기능. v2 앱에서는 쓰지 않고 서버에만 남아 있다.

| 화면 버튼 | 메서드 | 경로 | 본문 |
| --- | --- | --- | --- |
| 확인 요청 목록 | GET | /api/helper/{helperId}/requests | |
| 수락하기 | POST | /api/helper/{helperId}/cases/{caseId}/accept | |
| 지금 못 가요 | POST | /api/helper/{helperId}/cases/{caseId}/decline | |
| 도착했어요 | POST | /api/helper/{helperId}/cases/{caseId}/arrive | |
| 확인 결과 | POST | /api/helper/{helperId}/cases/{caseId}/result | `{"result":"OK"}` OK · ABSENT · NEED_HELP |
| 음성 보고 보내기 | POST | /api/helper/{helperId}/cases/{caseId}/report | `{"text":"받아 적은 글"}` |

## AI 안부전화

> v2: `callSummary` 동의가 없으면 `GET /api/guardian/parents/{seniorId}/calls` 는 받았는지·시각·위급 여부만 보낸다 (`items`·`summary`·`followUps`·`transcript`는 비움).

| 사용처 | 메서드 | 경로 | 설명 |
| --- | --- | --- | --- |
| 자녀 앱 | GET | /api/guardian/parents/{seniorId}/calls | AI 안부전화 기록 (최신순, 아래 CallView) |
| 자녀 앱·관제 시연 | POST | /api/guardian/parents/{seniorId}/calls | 지금 AI 안부전화 걸기. 전화는 서버가 건다. 1분 안에 다시 걸거나 하루 `CARE_DAILY_CALL_MAX`(기본 6)번을 넘으면 429 |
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
| POST | /api/ops/demo/crisis/{id} | 시연: 모의 위기정보 `{"signals":["단전","건강보험료 3개월 체납"]}` → 가구 `crisis`에 `"단전 (모의)"`처럼 붙음. 빈 목록이면 지움. 실제 위기가구 정보(한국사회보장정보원)는 개인 단위라 지자체 권한으로만 연계되어 쓰지 않는다 |

snapshot에 `weather`가 붙고, 가구(HouseholdView)와 확인 건(CaseView)에 `focus`(오늘 집중 확인), `risk`가 붙는다. 가구에는 `vulnerable`(예: "한랭 취약(난방비 부담)"), `missedCalls`, `lastActivity`, `crisis`(모의 위기정보, 늘 "(모의)"로 끝남. 관할 시연 가구의 약 15%에 미리 있음, 위험 점수 +2)도 있다.
진행 중인 확인 건은 119 → 위험 점수 높은 순 → 최근 순으로 온다.

## 관제 지도 (서울 전체)

| 메서드 | 경로 | 설명 |
| --- | --- | --- |
| GET | /api/map/live | 5분 캐시. `er`: 병원 id(hpid) → `{name, er, ward, surgery, updated}` (응급실·입원실·수술실 가용병상, 0 이하 = 없음), `missing`: `{total, dementia, dementiaSeoul, checked}` (실종경보 건수만, 개인정보 없음), `errors` |
| GET | /data/{name}.json | 고정 레이어. `dementia` 치매안심센터, `er` 응급실 위치, `fire119` 119안전센터, `police` 지구대·파출소, `ltc` 장기요양기관, `shelter` 한파쉼터, `oldman_spots` 보행노인 사고 다발지역 — 모두 `{title, source, items:[{name, lat, lng, gu, …}]}`. `dong` 행정동 GeoJSON (properties: `alone` 독거노인, `pop65`, `solo65` 65세+ 1인가구, `iso65` 외출·소통 모두 적은 65세+) |

고정 레이어는 `data-tools/build_layers.py`가 원본(다운로드 파일 폴더)과 공공 API로 만든다. 원본이 바뀌면 다시 돌리면 `static/data/`에 바로 쓴다. 건물은 `data-tools/build_buildings.py` → `static/data/buildings/{시군구코드}.json.gz`.

부모님 등록(`POST /api/accounts/guardians/{gid}/parents`)에 `address`(도로명·지번 주소)를 넣으면 서버가 카카오로 좌표와 행정동을 찾는다. `dong`은 비워도 된다(주소로 찾음). 가구(HouseholdView)·확인 건(CaseView)에 `lat`, `lng`가 붙고, 관제 지도는 확인 건이 생기면 그 집으로 옮겨 가까운 응급실(병상 있는 곳) 3곳·치매안심센터·(한파 특보 때) 한파쉼터를 잇는다. 시연 가구 좌표는 동 한가운데 근처 값.

## 한파·폭염 (분석 → 안부 → 판단 → 대응)

> 이전 기획(v1 먼저봄) 기능. v2 앱에서는 쓰지 않고 서버에만 남아 있다.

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
