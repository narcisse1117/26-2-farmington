#!/usr/bin/env bash
# VM 안에서 실행. 처음 설치와 업데이트 둘 다 이 스크립트 하나로 한다.
# 처음: curl -fsSL https://raw.githubusercontent.com/monggu03/test/main/deploy/setup-vm.sh | sudo bash
# 업데이트(main 새로 받아 다시 빌드·재시작): sudo bash /opt/meonjeobom/deploy/setup-vm.sh
set -euo pipefail

REPO=https://github.com/monggu03/test.git
APP=/opt/meonjeobom
IP=$(curl -fsS -H 'Metadata-Flavor: Google' \
  http://metadata.google.internal/computeMetadata/v1/instance/network-interfaces/0/access-configs/0/external-ip)
DOMAIN="$(echo "$IP" | tr . -).sslip.io"

echo "== 1. 패키지 (Java 21, git, Caddy)"
if ! command -v java >/dev/null || ! command -v caddy >/dev/null; then
  apt-get update -qq
  apt-get install -y -qq openjdk-21-jdk-headless git curl debian-keyring debian-archive-keyring apt-transport-https gpg
  curl -1sLf https://dl.cloudsmith.io/public/caddy/stable/gpg.key | gpg --dearmor --yes -o /usr/share/keyrings/caddy-stable-archive-keyring.gpg
  curl -1sLf https://dl.cloudsmith.io/public/caddy/stable/debian.deb.txt > /etc/apt/sources.list.d/caddy-stable.list
  apt-get update -qq && apt-get install -y -qq caddy
fi

echo "== 2. 메모리 부족 대비 스왑 2GB (빌드용)"
if ! swapon --show | grep -q /swapfile; then
  fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile >/dev/null && swapon /swapfile
  grep -q /swapfile /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi

echo "== 3. 코드 받기"
id -u meonjeobom >/dev/null 2>&1 || useradd --system --home "$APP" --shell /usr/sbin/nologin meonjeobom
if [ -d "$APP/.git" ]; then
  # 폴더 주인(meonjeobom)으로 실행해야 git이 "dubious ownership"으로 막지 않음
  sudo -u meonjeobom git -C "$APP" fetch -q origin
  sudo -u meonjeobom git -C "$APP" reset -q --hard origin/main
else
  git clone -q "$REPO" "$APP"
fi
chown -R meonjeobom:meonjeobom "$APP"
echo "   코드: $(sudo -u meonjeobom git -C "$APP" log --oneline -1)"

echo "== 4. 빌드"
cd "$APP/backend"
sudo -u meonjeobom sh gradlew -q bootJar -x test
JAR=$(ls build/libs/*.jar | grep -v plain | head -1)
ln -sf "$APP/backend/$JAR" "$APP/app.jar"

echo "== 5. .env 확인"
if [ ! -f "$APP/.env" ]; then
  echo "!! $APP/.env 가 없음. 키를 넣은 뒤 다시 실행: sudo nano $APP/.env  (PC의 .env 내용을 붙여넣기)"
fi
for k in OPS_KEY GEMINI_API_KEY; do
  if grep -q "^$k=." "$APP/.env" 2>/dev/null; then echo "   $k 채워짐"; else echo "!! $k 비어 있음"; fi
done
grep -q "^OPS_KEY=." "$APP/.env" 2>/dev/null || echo "!! OPS_KEY 가 없으면 관제 대시보드가 누구에게나 열립니다: sudo nano $APP/.env 에 OPS_KEY=길고맞히기어려운값"
chmod 600 "$APP/.env" 2>/dev/null || true
chown meonjeobom:meonjeobom "$APP/.env" 2>/dev/null || true

echo "== 6. 서비스 등록 (재부팅해도 자동 실행)"
cat > /etc/systemd/system/meonjeobom.service <<UNIT
[Unit]
Description=meonjeobom server
After=network-online.target

[Service]
User=meonjeobom
WorkingDirectory=$APP/backend
Environment=SERVER_ADDRESS=127.0.0.1
Environment=TZ=Asia/Seoul
ExecStart=/usr/bin/java -Xmx512m -Duser.timezone=Asia/Seoul -jar $APP/app.jar
Restart=always
RestartSec=3

[Install]
WantedBy=multi-user.target
UNIT
systemctl daemon-reload
systemctl enable -q meonjeobom
systemctl restart meonjeobom

echo "== 7. HTTPS (Caddy가 인증서를 자동으로 받음)"
cat > /etc/caddy/Caddyfile <<CADDY
$DOMAIN {
	encode gzip
	# DB 관리 화면·서버 내부 정보는 바깥에 내보내지 않는다 (건강 확인만)
	@internal {
		path /h2-console* /actuator*
		not path /actuator/health
	}
	respond @internal 404
	reverse_proxy 127.0.0.1:8080 {
		# SSE(실시간 관제)가 끊기지 않게 바로바로 내보냄
		flush_interval -1
	}
}

# 인증서가 안 받아질 때 쓰는 예비 주소 (http://IP)
http://$IP {
	@internal {
		path /h2-console* /actuator*
		not path /actuator/health
	}
	respond @internal 404
	reverse_proxy 127.0.0.1:8080 {
		flush_interval -1
	}
}
CADDY
systemctl reload caddy || systemctl restart caddy

echo "== 8. 확인"
echo "   서버가 켜지는 중 (1~3분)"
for i in $(seq 1 90); do curl -fsS -o /dev/null 127.0.0.1:8080/actuator/health 2>/dev/null && break; sleep 2; done
curl -fsS -o /dev/null 127.0.0.1:8080/actuator/health && echo "서버 OK" || { echo "서버가 안 뜸: journalctl -u meonjeobom -n 50"; exit 1; }
echo
echo "대시보드 : https://$DOMAIN"
echo "앱 주소  : https://$DOMAIN/"
echo "로그     : journalctl -u meonjeobom -f"
