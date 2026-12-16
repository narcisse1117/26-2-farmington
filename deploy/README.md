# GCP VM 배포

서버 1대(e2-small, 서울)에 Spring 서버 + Caddy(HTTPS)를 올린다. 앱·대시보드 모두 `https://<IP를 -로>.sslip.io` 하나를 본다.
서버 상태가 메모리에 있으므로 VM은 꼭 1대만 둔다.

## 처음 한 번

1. [GCP 콘솔](https://console.cloud.google.com) 오른쪽 위 Cloud Shell 열기 (프로젝트에 결제 계정이 연결돼 있어야 함)
2. Cloud Shell에서
   ```
   git clone https://github.com/monggu03/test.git && cd test
   bash deploy/gcp-create-vm.sh
   gcloud compute ssh meonjeobom --zone asia-northeast3-a
   ```
3. VM 안에서
   ```
   curl -fsSL https://raw.githubusercontent.com/monggu03/test/main/deploy/setup-vm.sh | sudo bash
   sudo nano /opt/meonjeobom/.env      # PC의 .env 내용을 붙여넣고 저장 (Ctrl+O, Enter, Ctrl+X)
   sudo bash /opt/meonjeobom/deploy/setup-vm.sh
   ```
4. 마지막에 찍힌 주소를 브라우저로 열면 대시보드. 앱은 `android/gradle.properties` 등에 이 주소를 넣고 빌드

## 코드를 고친 뒤 (main에 push한 다음)

```
gcloud compute ssh meonjeobom --zone asia-northeast3-a --command "sudo bash /opt/meonjeobom/deploy/setup-vm.sh"
```

## 로그·재시작

```
journalctl -u meonjeobom -f          # 서버 로그
sudo systemctl restart meonjeobom    # 재시작 (메모리 상태는 초기화됨)
```

## 주의

- `.env`는 VM의 `/opt/meonjeobom/.env`에만 둔다. 저장소·채팅에 붙이지 않는다
- 서버에 로그인이 없어서 주소를 아는 사람은 누구나 시연 제어·초기화를 부를 수 있다 (해커톤용)
- HTTPS 인증서가 안 받아지면(sslip.io 발급 한도) `journalctl -u caddy` 확인. 급하면 앱은 `http://<IP>/`로도 접속 가능 (앱이 http 허용)


## 운영 메모

- 건강 확인: `curl -s https://<도메인>/actuator/health` → `{"status":"UP"}`. 바깥에는 이것만 열려 있고 `/h2-console`·다른 `/actuator`는 Caddy 가 404
- DB 백업: 매일 04:10 `/opt/meonjeobom/backend/data/backup/meonjeobom-날짜.zip` (최근 7개). 되살리기: `sudo systemctl stop meonjeobom` → zip 을 풀어 나온 `meonjeobom.mv.db`로 `backend/data/meonjeobom.mv.db`를 바꾸고 → `sudo systemctl start meonjeobom`
- 다른 곳에도 두려면 Cloud Shell 에서: `gcloud compute scp meonjeobom:/opt/meonjeobom/backend/data/backup/*.zip . --zone asia-northeast3-a`
- `.env` 필수: `OPS_KEY`(관제 잠금). 앱이 토큰을 보내면 `AUTH_REQUIRED=true`. 푸시·전화 인증은 `FIREBASE_CREDENTIALS` (docs/firebase.md)
