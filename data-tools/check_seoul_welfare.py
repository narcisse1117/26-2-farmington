"""서울시 복지서비스 상세 정보(한국사회보장정보원) 확인
실행: conda activate farming → python check_seoul_welfare.py
서울 열린데이터 인증키(SEOUL_OPEN_KEY) 하나로 서울시 API는 따로 신청 없이 다 쓸 수 있다
"""
import json, urllib.request
from pathlib import Path

HERE = Path(__file__).parent
env = {}
for line in (HERE.parent / ".env").read_text(encoding="utf-8").splitlines():
    if "=" in line and not line.strip().startswith("#"):
        k, v = line.split("=", 1); env[k.strip()] = v.strip()
key = env.get("SEOUL_OPEN_KEY", "")
if not key:
    raise SystemExit("[확인 필요] .env 에 SEOUL_OPEN_KEY 가 비어 있음")

url = f"http://openapi.seoul.go.kr:8088/{key}/json/welfareServiceDe/1/100/"
js = json.loads(urllib.request.urlopen(url, timeout=20).read().decode("utf-8"))
body = js.get("welfareServiceDe")
if not body:
    raise SystemExit(f"[확인 필요] 응답: {json.dumps(js, ensure_ascii=False)[:300]}")
rows = body["row"]
print(f"[OK] 서울 복지서비스: 전체 {body['list_total_count']:,}건, 이번 {len(rows)}건")
print("     항목 이름:", list(rows[0].keys()))
words = ("노인", "어르신", "치매", "돌봄", "간병", "장기요양", "독거", "긴급")
hits = [r for r in rows if any(w in json.dumps(r, ensure_ascii=False) for w in words)]
print(f"     이번 100건 중 노인·돌봄 관련 {len(hits)}건, 예시:")
for r in hits[:8]:
    print("      -", r.get("SERV_NM"))
