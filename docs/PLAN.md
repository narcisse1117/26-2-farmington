# 향덕 구현 계획 (해커톤 전 사전 코딩)

> **진행 상황 (12/16)**: 0~7단계 구현 끝, 서버 테스트 46개 통과. 남은 것은 8단계(배포·리허설).
> 계획과 다르게 한 것: ① 사고·동의·건강·보험·AI 통화 기록은 메모리에 두고 2초마다 H2 파일 DB(`app_state` 표, V4)에 JSON으로 저장, 서버를 켤 때 되살림 (`state/StateStore`; 테스트는 `app.state.persist=false`) ② 보험 캡처 읽기는 빼고 시연용 보험 등록 (`POST …/insurance/demo`) ③ 플레이북 키 `on` → `when` ④ 패키지는 `incident`(+ `engine`·`calc`·`data`·`tool`·`llm`), 컨트롤러는 `api/IncidentController` ⑤ 에이전트 상태에 `FAILED` 추가 ⑥ 앱은 SSE 대신 2초 폴링 ⑦ 앱은 49개 화면이 모두 이어진다. 로그인은 시연용(아무 번호·아무 숫자 6자리, 문자 안 나감)이고 가입 정보는 서버에 보내지 않는다: 누구로 들어오든 시연 가구(어머니 1, 자녀 101~103)에 붙는다. 워치 낙상·집 사진 점검·말벗·회복 리포트·알림 목록은 예시 값 화면.
> 시연: 대시보드나 curl 로 `POST /api/ops/demo/replay?scenario=fracture&speed=5` (끝까지 약 20초), 처음으로는 `POST /api/ops/incidents/reset`.

이 문서는 한 번에 끝까지 구현하기 위한 작업 순서다. 위에서부터 차례로 하고, 각 단계의 "완료 조건"을 확인한 뒤 다음으로 넘어간다.
규칙·설계 원칙은 `CLAUDE.md`, API 모양은 `docs/api.md`의 "사고 대응 (v2)", 화면은 `docs/screens.md`와 `docs/design/*.png`가 기준이다.

마감: 2026-12-18 17:00 대회 시작 전까지 시연 경로가 끝까지 돌아야 한다.

## 0. 시작 전 확인

- `cd backend && rm -rf build/test-results && bash gradlew test` → 기존 테스트 전부 통과 확인 (깨진 상태에서 시작하지 않는다).
- `.env`는 저장소 루트에 있다. 키 값은 출력하지 않는다. 확인은 `grep -c '^GEMINI_API_KEY=.\+' .env` 처럼 "채워졌는지"만.
- 안드로이드: Android Studio에서 `android/` 열고 한 번 빌드. Gradle JDK 17~24.

## 1. 백엔드 엔진 뼈대 (가짜 에이전트로 흐름만)

새 패키지 `com.meonjeobom.incident`. 기존 `care`(먼저봄 확인 건)는 건드리지 않고 옆에 만든다. SOS만 나중에 연결한다.

```
incident/
  domain/      Incident, IncidentType, Stage, AgentKind, AgentRun(state, headline, findings),
               Finding, Source, RoleCard, DecisionCard, Deadline, Money, TimelineEntry
  playbook/    Playbook, Step, PlaybookLoader (resources/playbooks/*.yml)
  engine/      CaseState(공유 상태), PlaybookRunner(DAG 병렬 실행), StepContext, StepResult
  agent/       Agent 인터페이스 + CareAgent, CostAgent, AdminAgent, MediatorAgent, PreventAgent
  tool/        도구 (데이터 조회·계산). 2단계에서 채운다
  llm/         Explainer(설명 문장), TypeClassifier(메모→사고 종류). 3단계
  store/       IncidentStore (메모리, ConcurrentHashMap)
  api/         GuardianIncidentController, SeniorIncidentController, IncidentStreamController
  demo/        DemoReplay (resources/demo/*.json)
```

- `build.gradle`에 `implementation 'com.fasterxml.jackson.dataformat:jackson-dataformat-yaml'` (버전은 Boot가 관리).
- 플레이북: `backend/src/main/resources/playbooks/{fracture,acute,missing,cognitive,isolation}.yml` 이미 초안 있음. 필드 뜻은 파일 맨 위 주석.
- `PlaybookRunner`
  - `Executors.newVirtualThreadPerTaskExecutor()` + `CompletableFuture`. `needs`가 모두 DONE/SKIPPED인 단계만 시작.
  - `skipIf` 식은 `!admitted`, `!consent.insurance`, `type == MISSING` 정도만 지원하는 작은 파서로 충분 (SpEL 써도 됨).
  - `blocking: true` 단계(첫 칸)가 끝나기 전엔 다른 단계를 시작하지 않는다.
  - 단계 상태가 바뀔 때마다 `CaseState`에 쓰고 `SseHub`로 `change` 이벤트 (`/api/incidents/{id}/stream`).
  - 한 단계가 예외로 실패해도 다른 단계는 계속. 실패 단계는 `state: FAILED` + headline "다시 시도 중" (API 문서의 WAITING·RUNNING·DONE·SKIPPED에 FAILED 추가하고 문서도 고친다).
  - `replanOn: [DISCHARGE]` → 퇴원 통보 API가 오면 해당 단계들만 다시 돈다.
- 가짜 에이전트: 각자 `Thread.sleep(300~1200ms)` 뒤 고정 headline·finding을 돌려준다. 이걸로 병렬·순서·SSE를 먼저 검증한다.
- 사고 API (docs/api.md 4·5절): 열기, 진행 중 사고, 사고 화면(자녀용), 종류 바꾸기, SSE.
- 부모님 SOS(`POST /api/senior/{id}/sos`, 기존)에서 사고 건을 `ACUTE`로 같이 연다 (기존 동작은 유지).

완료 조건
- `PlaybookRunnerTest`: fracture에서 first가 끝나기 전 cost/admin/care가 시작 안 함, 세 단계가 겹쳐 실행됨(시작·끝 시각으로 확인), mediate는 셋이 끝난 뒤 시작.
- missing에서 COST·CARE가 SKIPPED.
- 한 단계 예외 → 나머지 DONE, 그 단계 FAILED.
- `curl`로 사고 열기 → SSE에서 change 이벤트가 단계 수만큼 옴.

## 2. 도구 (데이터·계산은 전부 코드)

숫자는 코드가 계산하고 LLM은 설명만 쓴다. 도구마다 결과에 `Source(label, at)`를 단다.

| 도구 | 하는 일 | 데이터 |
| --- | --- | --- |
| `nearestEr` | 어머님 좌표에서 가까운 응급실 3곳 + 병상 | `static/data/er.json` + 실시간 병상 API(공공데이터포털, `DATA_GO_KR_KEY`). 실패하면 데모 값 |
| `nearestPolice` | 가까운 지구대·파출소 | `static/data/police.json` |
| `safe182Count` | 실종 경보 건수만 (개인정보 X) | 기존 `MapLive`/safe182 |
| `dementiaCenter` | 치매안심센터·구별 치매 현황 | `dementia.json`, `dementia_stats.json` |
| `contactLadder` | 자녀 → 주민센터 → 119 단계 | 코드 규칙 |
| `matchCoverages` | 담보 81개 중 이번 사고(상해·입원·간병·수술)에 걸리는 것 | 보험 Policy + 사고 종류 규칙표 |
| `estimateCost` | 총비용·보험·지원·실부담 | `CostCalculator` (아래 기준 값) |
| `supportPrograms` | 긴급복지 의료지원, 재난적의료비, 본인부담상한제, 퇴원환자 단기 돌봄 | 규칙표 (`resources/rules/support.yml`) |
| `ltcGrade` | 장기요양 등급 안내 + 평가등급 높은 기관 | `ltc.json` |
| `compareHospitals` | 입원 병원 3곳 비교 | `er.json` 상위 3 |
| `homecareCenters` | 재택의료센터·통합돌봄 자원 | `homecare.json`, `care.json` |
| `durElderly` | 노인주의 약 확인 | 데모 규칙 (수면제·진정제 키워드) |
| `detectConflicts` | 에이전트 결과끼리 부딪히는 것 | `ConflictDetector` |
| `makeRoles` / `makeDecisions` / `makeDeadlines` | 역할 카드·결정 카드·마감 | 코드 규칙 + 가족 거리 |
| `homeHazards` / `accidentSpots` / `nextEntrance` | 예방 | `oldman_spots.json`, `care.json` |

계산 기준 값 (디자인·데모와 같아야 함, 단위 원):

- 외상골절 예상: 수술·입원 1,600,000 / 비급여 600,000 / 간병 2주 1,200,000 / 재활 8주 600,000 / 상급병실 200,000 → 총 4,200,000
- 보험: 실손 4세대 입원 80% + 간병인 사용일당 20,000 × 14일 → 2,100,000
- 지원: 퇴원환자 단기 돌봄 300,000 → 실부담 1,800,000
- 분담 "간병 반영": 1/3씩(600,000) 시작, 민수 간병 2일 = 300,000 상당을 빼서 민수 300,000, 나머지 둘이 남은 금액을 나눠 750,000 / 750,000
- 결정 카드: A 요양병원 4주 실부담 2,480,000 (간병인 일당 담보가 요양병원 제외) / B 집 + 간병인 2주 + 방문요양 960,000
- `ConflictDetector`: CARE가 `location=요양병원`을 권하고 보험 담보 이름에 "요양병원 제외"가 있으면 결정 카드 생성

완료 조건
- `CostCalculatorTest`, `SplitCalculatorTest`, `ConflictDetectorTest`가 위 숫자와 똑같이 나옴.
- 동의 `insurance:false`면 `matchCoverages`가 빈 결과, `estimateCost`는 보험 0으로 계산.

## 3. Gemini (설명·분류만)

- Spring AI 1.1.8 `ChatClient` (빈은 `agent/AiConfig.java`). 키가 없거나 `DEMO_MODE=true`면 템플릿 문장으로 대체 → 시연이 API 상태에 흔들리지 않는다.
- `Explainer`: 도구 결과(숫자 포함)를 받아 headline·설명 한두 문장. 프롬프트에 "숫자를 바꾸거나 새로 만들지 말 것, 주어진 숫자만 인용". 응답에 원래 없는 숫자가 있으면 버리고 템플릿 사용 (코드로 검사).
- `TypeClassifier`: 자녀가 쓴 메모 → FRACTURE/ACUTE/MISSING/COGNITIVE/ISOLATION. 키워드 규칙을 먼저 쓰고, 애매할 때만 LLM. 입구 버튼이 있으면 버튼이 우선.
- 도구 호출 스파이크: `nearestEr`, `matchCoverages` 두 도구를 `@Tool`로 노출해서 Gemini가 부르는지 시험만 한다. 본 흐름은 플레이북이 도구를 부른다 (LLM이 순서를 정하지 않음).
- 개인정보: 이름·주민번호·주소·전화는 LLM에 보내지 않는다. 대회 원본 데이터도 그대로 보내지 않는다.

완료 조건: 키 없이도 전체 흐름이 끝까지 돌고, 키가 있으면 headline이 자연스러운 문장으로 바뀐다.

## 4. 동의·건강·보험 (평소)

- Flyway `V4__consent_health_insurance.sql`: consent, health, insurance_policy, coverage 테이블.
- API (docs/api.md 1~3절). 보험 캡처는 해커톤 범위에선 **데모 Policy 2개를 넣는 버튼**으로 대신해도 된다 (`POST /api/ops/demo/insurance`). 실제 캡처 읽기는 시간이 남으면.
- 동의 안 한 항목은 서버가 쓰지 않는다 (`insurance:false`면 업로드 400).

## 5. 역할·결정·돈·마감·부모님 화면·데모 재생

- 역할 수락/거절/완료, 결정 투표(전원 같은 안이면 DECIDED), 퇴원 통보 → replan, 분담 요청/기여/동의 (docs/api.md 5~7절).
- 부모님용 `GET /api/senior/{id}/incident`: 형제 분담·투표는 절대 넣지 않는다 (테스트로 확인).
- `POST /api/ops/demo/replay?scenario=fracture` → `resources/demo/fracture.json` 대본대로 사고를 열고 시각을 앞당겨 진행 (시연 버튼). `scenario=missing`도.
- `resources/demo/fracture.json`, `missing.json` 초안 있음 (가족·건강·보험·병원·기대 숫자).

완료 조건: `IncidentFlowTest` — 사고 열기 → 에이전트 완료 → 역할 3개 → 민수 거절 → 재제안 → 결정 투표 3표 → 퇴원 통보 → replan → 분담 요청 → 3명 동의 → 마감 목록. 부모님 응답에 `money`·`split`·`votes` 없음.

## 6. 안드로이드 v2 (시연 경로 먼저)

`docs/screens.md`의 P0 화면부터. 디자인은 `docs/design/NN_<ID>.png`를 그대로 따른다.

- 테마 교체: `ui/theme/Theme.kt` 색·모서리를 v2 토큰으로 (screens.md 맨 아래).
- 공통 컴포넌트: `PrimaryButton`, `SecondaryButton`, `Card`, `Pill`(상태 칩), `SourceChip`, `ListRow`, `ChildTabBar`(홈·사고·회복·가족·설정), `Avatar`(지/수/서).
- 데이터: Retrofit `data/Api.kt`에 v2 엔드포인트 추가. 사고 화면은 3초 폴링 (SSE는 선택).
- 역할 분기: 부모님 앱(탭 없음, 큰 글씨) / 자녀 앱(탭 5개). 시연 기기 2대 = 부모님 폰 1, 자녀 폰 1 (나머지 형제는 대시보드나 에뮬레이터).
- 기존 당번(helper) 화면·라우트는 지운다.

완료 조건: 부모님 폰 '도와주세요' → 자녀 폰 알림 화면 → 상황 알리기 → 사고 화면에서 에이전트 4개가 차례로 '완료' → 브리핑·역할 → 결정 → 비용·분담 → 마감 → 부모님 폰 '지금 상황'까지 실제 서버로 이어짐.

## 7. AI 안부전화 연결 (승현 담당과 맞물림)

- 한국AI통신 향덕용 안부 에이전트 ID를 `.env` `KAT_AGENT_ID`에 (값은 승현이 개인적으로 전달).
- 통화 결과 웹훅 → `CallSummarizer`(Gemini) → `callSummary` 동의 확인 → 가족 피드·통화 기록 API.
- 실제 전화는 팀원 번호로만 (`DEMO_PARENT_PHONE`).

## 8. 마무리

- `docs/api.md`에서 '먼저봄'(당번, 한파·폭염) 절 정리.
- VM 배포 (`deploy/setup-vm.sh`), VM `.env`에 `GEMINI_API_KEY` 들어갔는지 "채워짐"만 확인.
- 시연 리허설: 데모 재생 버튼으로 외상골절 3분 안에 끝까지, Q&A용 실종 1분.
- 커밋은 단계마다 작게. 커밋 메시지는 한국어로 무엇을 했는지.
