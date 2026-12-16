# 향덕 (向德) Multi-AI Agent

파밍톤 해커톤 4번 주제 출품작. 대회: 2026-12-18 17:00 ~ 12-19 08:00, 발표 5분, 사전 코딩 허용.
**한 줄 정의:** 부모님이 다치거나 일이 생긴 날, 흩어진 형제가 한 화면에서 무엇을·누가·언제까지 할지 같이 정한다.
감지는 입력일 뿐이고, 차별점은 사고 뒤 가족의 결정을 돕는 AI 에이전트 5명이다.

이전 기획 '먼저봄'(독거 어르신 안부전화 + 당번·한파폭염)의 규칙은 `docs/CLAUDE_v1_먼저봄.md`에 남겨 뒀다. 당번 앱, 한파·폭염, 위험 점수는 정리 대상이다. 가족 연결(가입), 부모님 SOS, AI 안부전화는 그대로 쓴다.

## 역할

- 개발: 이도윤 — 앱(Android)·백엔드 전부. 오승현 — 한국AI통신 안부전화 에이전트, Gemini 키, GCP VM.
- 기획: 장준수·김용은 — 계획서, 발표, 동적 PPT.

## 기준 자료 (이 순서로 읽는다)

- `docs/FABLE_START.md` — 처음 시작할 때 붙여 넣는 프롬프트
- `docs/PLAN.md` — 작업 순서 0~8단계, 단계마다 완료 조건(테스트)과 계산 기준 숫자
- `docs/screens.md` — 화면 49개 목록, 우선순위(P0 시연 경로), 라우트·API, 디자인 토큰
- `docs/design/NN_<ID>.png` — 화면 그림 (이대로 만든다)
- `docs/api.md` — "사고 대응 (v2)" 절이 기준. API를 바꾸면 같이 고친다
- `backend/src/main/resources/playbooks/*.yml` — 사고 5종 플레이북 초안 (필드 설명은 fracture.yml 맨 위)
- `backend/src/main/resources/demo/*.json` — 시연 대본과 기대 숫자 (테스트 기준값)
- `backend/src/main/resources/rules/support.yml` — 지원 제도 규칙표
- 원본: 디자인 캔버스 https://claude.ai/artifact/8rfiqbXGHHoJmMF566BSgw · Figma "2026 파밍톤 망고팀"의 '향덕 앱 전체 화면' 페이지 · 기획 정리 v2 https://claude.ai/artifact/Rs4QMifvZoyff9o4bxeJcp

## 핵심 설계

**5대 사고 = 입구** (`type`): `FRACTURE` 외상골절(메인 시연) · `ACUTE` 급성통증 · `MISSING` 안전실종 · `COGNITIVE` 인지장애 · `ISOLATION` 심리고립.
**에이전트 5명** (`agent`): `CARE` 치료·회복 · `COST` 비용 · `ADMIN` 행정 · `MEDIATOR` 중재 · `PREVENT` 예방.

- 같은 5명이 사고마다 다른 의존 그래프(플레이북)로 돈다:
  첫 칸 단독 실행(응급실 / 112 / 검진 예약 / 연락 사다리) → 비용·행정·치료회복 **병렬** → 중재가 결과를 모아 역할 카드·A/B 결정 카드 → 예방이 다음 입구로.
- 입원형(골절·급성)은 전체 엔진, 비입원형(실종·인지·고립)은 얇은 경로. 입원·요양으로 넘어가면 `admitted:true`로 전체 엔진에 합류.
- **입구 버튼이 플레이북을 고른다.** LLM은 자유 입력 메모를 사고 종류로 분류할 때만 쓴다.
- **숫자는 코드가 계산하고 LLM은 설명만 쓴다.** 결과마다 출처 칩(`source`)을 단다.
- 충돌은 코드로 찾는다. 예: 치료회복이 요양병원을 권했는데 간병인 일당 담보가 "요양병원 제외" → 결정 카드로 올린다.
- 돈은 누구 돈인지로 화면을 나눈다: 보험금(어머님 명의 청구)은 어머님 화면에도, **형제 분담은 자녀 앱에만**.
- 동의: 기본 정보는 필수, 건강·보험·통화 요약은 어머님이 항목별로 켜고 끈다. 동의 안 한 항목은 서버가 쓰지 않는다.
- 보험: 온보딩 때 어머님 폰에서 보장내용 스크롤 캡처 한 번(막힌 앱은 목록 화면 한 장). 상품 버전(예: 2207.2)으로 약관을 찾고, 사고 때 81개 담보 중 걸리는 5~6개만 보여 준다.
- `DEMO_MODE` 재생: 시연이 외부 API 상태에 흔들리지 않게 사고 흐름을 다시 재생할 수 있어야 한다.

## 구현 범위 (해커톤)

진짜로 동작: **외상골절 처음부터 끝까지** (사고 알림 → 상황 알리기 → 첫 칸 병원 → 브리핑·역할 → 결정 카드 → 비용·분담 → 마감 → 회복) + **실종 첫 칸**(Q&A에서 "실종이면요?" 라이브).
나머지 화면은 고정 데이터로 보여 줘도 된다. 25칸 매트릭스(5사고 × 5에이전트) 중 실제 데이터 14칸, AI 초안 6칸, 로드맵 5칸.

## 작업 순서

`docs/PLAN.md`를 따른다. 요약: 0 기존 테스트 통과 확인 → 1 엔진 뼈대(가짜 에이전트) → 2 도구·계산 → 3 Gemini(설명·분류만, 키 없으면 템플릿) → 4 동의·건강·보험 → 5 역할·결정·돈·마감·데모 재생 → 6 안드로이드 v2(P0 먼저) → 7 AI 안부전화 연결 → 8 정리·배포·리허설.

## 기술 메모

- 서버: Spring Boot 3.5 · Java 21 · Gradle · H2(PostgreSQL 모드) + Flyway · JPA · SSE. 테스트 `bash gradlew test` (`build/test-results` 지우고 돌리기).
- Spring AI **1.1.8** (`spring-ai-starter-model-google-genai`). 2.x는 Boot 4가 필요해서 안 쓴다. 키가 비어도 서버가 뜨도록 `agent/AiConfig.java`가 자리표시 키로 Client를 만든다.
- 모델: `GEMINI_MODEL` (기본 gemini-3.5-flash). 기존 `CallSummarizer`는 REST로 직접 부른다.
- 안부전화: 한국AI통신 관리형 AI 에이전트 (`external/KatVoiceCall.java`, `.env`의 `KAT_*`). 예전 `KAT_AGENT_ID_COLD/HEAT`는 한파·폭염용이라 향덕용 안부 에이전트를 새로 만든다. 통화 결과는 웹훅으로 받는다.
- 공공데이터: `data-tools/`가 만든 결과만 `backend/src/main/resources/static/data/`에 둔다 (통합돌봄 자원, 재택의료센터, 정신건강기관, 구별 치매현황, 장기요양 평가등급 등).
- 배포: GCP VM에서 `sudo bash /opt/meonjeobom/deploy/setup-vm.sh`, 환경변수는 VM의 `/opt/meonjeobom/.env`. VM 주소·계정은 팀 노션.

## 꼭 지킬 규칙 (보안·데이터)

- API 키는 `.env`에만 둔다. 커밋하지 않고, 채팅·단톡방에 붙여 넣지 않는다. 확인할 땐 값이 아니라 "채워짐/비어 있음"만 본다.
- 카카오 어드민 키는 쓰지 않는다.
- 레포는 **공개**다. 원본 다운로드 데이터는 레포 밖(`C:\Dev\Farming\다운로드 파일`)에 두고 드라이브로만 공유한다.
- 대회 보안서약 데이터는 외부 배포·상업 이용·논문 사용 금지. 공개 레포에 올리지 않고, 원본을 외부 LLM에 그대로 보내지 않는다.
- 실제 어르신 번호로 전화하지 않는다. 테스트는 팀원 번호로만.
- 실종 검색(safe182 등) 응답에는 실종자 개인정보가 있다 → 건수만 쓰고 이름·사진·주소는 보여 주지 않는다.
- 시연에 실제 보험을 쓰면 당사자 동의를 받고 이름·주민번호·주소·전화·계약번호·계좌를 가린다. 학습에 쓰이지 않는 유료 Gemini 키를 쓴다.
- 화면 속 이름·금액·병원은 예시다. 실제 신고·문자는 보내지 않는다.

## 앱 코드 구조 (`android/app/src/main/java/com/meonjeobom/app/`)

```
MainActivity.kt          테마 + AppNav
data/Api.kt              Retrofit (서버 주소는 app/build.gradle.kts의 API_BASE_URL)
ui/Routes.kt             화면 이름 상수
ui/AppNav.kt             모든 화면 이동 (NavHost)
ui/theme/Theme.kt        AppColors, Theme, ParentScale
ui/components/           AppScaffold, 버튼 등 공통
ui/common/ ui/parent/ ui/guardian/   역할별 화면
```

- 화면 이동은 `AppNav.kt`에서만 정한다. 화면 함수는 `onBack`, `onNext` 같은 콜백만 받는다.
- v2 디자인: 흰 바탕, 파란 버튼 `#3182F6`(높이 56, 모서리 18), 제목 27px 굵게 `#191F28`, 카드 `#F9FAFB` 테두리 없음·모서리 20, 회색 글자 `#6B7684`. 부모님 화면은 큰 글씨(버튼 62~72dp).
- 자녀 앱 하단 탭 5개: 홈 · 사고 · 회복 · 가족 · 설정. 부모님 앱은 탭 없음.
- 터치 영역 44dp 이상, 부모님 버튼 72dp 이상.

## 빌드 주의

- Gradle 8.14는 JDK 17~24에서 돈다. Android Studio의 JDK가 25면 실패 → Gradle JDK를 17~24로.
- 프로젝트 경로에 한글이 있으면 안드로이드 빌드가 막힌다.
