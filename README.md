# 먼저봄

2026 FARMing-thon 4번 주제 프로젝트. 지금은 기획 확정 전 **틀**만 있음.

## 구조

```
backend/    Spring Boot 3.5 · Java 21 · Gradle   (서버 + 관제 대시보드 정적 페이지)
android/    Kotlin · Jetpack Compose              (부모 / 자녀 / 당번 앱)
docs/       API 초안
docker-compose.yml   PostgreSQL
```

## 서버 실행

```bash
cd backend
./gradlew bootRun          # Windows: gradlew.bat bootRun
```

- 기본은 H2(설치 필요 없음). PostgreSQL을 쓰려면 `docker compose up -d` 후 `./gradlew bootRun --args='--spring.profiles.active=postgres'`
- http://localhost:8080 → 관제 대시보드 틀 (실시간 이벤트 연결 확인용)
- 테스트: `./gradlew test`

## 앱 실행

1. Android Studio → Open → `android` 폴더
2. Gradle Sync 후 에뮬레이터에서 Run
3. 시작하기 → 역할 선택 (부모님 / 자녀·보호자 / 당번)
   - 지금은 **화면 껍데기**: 화면마다 "들어갈 내용"과 다음 화면으로 가는 (임시) 버튼만 있음
   - 부모: 홈의 "도와주세요" → 5초 안에 취소 가능 → 서버로 신고 + 전화 앱에 119 띄움(자동 발신 아님)
   - 자녀: 홈 탭의 부모 상태 카드 (서버의 `/api/guardian/parents/1/status`)
   - 화면 목록과 이동 규칙은 `CLAUDE.md` 참고
   - Gradle JDK는 17~24 (Android Studio 기본 JDK가 25면 빌드 실패)
4. 에뮬레이터는 `10.0.2.2:8080`으로 노트북 서버에 접속함
5. **실기기(USB 연결)**: `android/local.properties`에 `api.baseUrl=http://127.0.0.1:8080/` 한 줄을 넣고 다시 빌드한 뒤,
   `adb reverse tcp:8080 tcp:8080` 실행 (USB를 다시 꽂으면 또 실행). 와이파이·IP 설정이 필요 없다.
   같은 와이파이로 접속하려면 `api.baseUrl=http://<노트북 IP>:8080/` (방화벽에서 8080 허용 필요)

## 패키지 (backend)

| 패키지 | 내용 |
| --- | --- |
| api | 부모·자녀·관제 API |
| agent | 예측·편성·확인·보고 에이전트 (빈 클래스, 기획 확정 후 구현) |
| external | 공공데이터·음성 전화·푸시 연동. 음성 전화는 한국AI통신(`KatVoiceCall`) 연결됨 |
| event | 대시보드 실시간 전송(SSE) |

## 규칙

- API 키는 `.env`에만 두고 커밋하지 않음 (`.env.example` 참고)
- API를 바꾸면 `docs/api.md`도 같이 수정
