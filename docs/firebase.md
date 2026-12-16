# Firebase 설정 (푸시 알림 · 전화 인증)

서버와 앱이 같은 Firebase 프로젝트를 쓴다. 키 파일은 레포에 올리지 않는다 (`.gitignore`: `google-services.json`, `secrets/`).

## 1. 프로젝트 만들기 (한 번)

1. https://console.firebase.google.com → 프로젝트 추가 → 이름 `hamkke-ieum` (애널리틱스는 꺼도 됨)
2. 프로젝트 설정 → 내 앱 → Android 추가 → 패키지 이름 `com.meonjeobom.app`
   - 전화 인증을 쓰려면 SHA-1·SHA-256을 넣는다 (앱 팀원 PC에서 `./gradlew signingReport`, debug 키)
3. `google-services.json` 다운로드 → **앱 팀원에게만** 드라이브로 (`android/app/`에 두고 커밋하지 않음)
4. Authentication → 시작하기 → 로그인 방법 → **전화** 사용 설정
   - 시연용: 전화 → "테스트용 전화번호"에 `+82 10-0000-0101` / `000000` 처럼 넣으면 문자가 안 가고 바로 된다
5. 프로젝트 설정 → 서비스 계정 → **새 비공개 키 생성** → JSON 파일 (서버용. 채팅·단톡방에 올리지 않는다)

## 2. 서버 (VM)

Cloud Shell에서 JSON 파일을 올린 뒤:

```
gcloud compute scp firebase-admin.json meonjeobom:/tmp/ --zone asia-northeast3-a
gcloud compute ssh meonjeobom --zone asia-northeast3-a --command "sudo mkdir -p /opt/meonjeobom/secrets && sudo mv /tmp/firebase-admin.json /opt/meonjeobom/secrets/ && sudo chown -R meonjeobom:meonjeobom /opt/meonjeobom/secrets && sudo chmod 600 /opt/meonjeobom/secrets/firebase-admin.json"
```

`.env`에 한 줄: `FIREBASE_CREDENTIALS=/opt/meonjeobom/secrets/firebase-admin.json` → 재시작. 대시보드 개발자 도구에 "푸시 켜짐"이 뜨면 된다.

## 3. 앱 (팀원)

- `com.google.gms.google-services` 플러그인, `firebase-bom`, `firebase-messaging`, `firebase-auth`
- 로그인: `PhoneAuthProvider`로 문자 확인 → `FirebaseAuth.currentUser.getIdToken(true)` → `POST /api/auth/firebase {"idToken"}` → 받은 `token` 저장
- 푸시: 로그인 뒤 `FirebaseMessaging.getInstance().token` → `PUT /api/auth/device {"token"}`, `onNewToken`에서도 같은 호출. 채널 `incident` 생성, 알림 `data.incidentId`로 사고 화면 열기
- Android 13+: `POST_NOTIFICATIONS` 권한 요청
- 로그아웃: `POST /api/auth/logout {"deviceToken"}`

자세한 모양은 `docs/api.md`의 '로그인과 권한', '푸시 알림'.
