"""경찰청 안전Dream 실종경보 API 확인
실행: conda activate farming → python check_safe182.py
.env (레포 루트) 에 SAFE182_ESNTL_ID, SAFE182_AUTH_KEY 필요
실종자 개인정보가 오므로 화면에는 건수와 항목 이름만 찍는다 (이름·사진·주소는 출력 안 함)
"""
import json, urllib.request, urllib.parse
from pathlib import Path

HERE = Path(__file__).parent
env = {}
for line in (HERE.parent / ".env").read_text(encoding="utf-8").splitlines():
    if "=" in line and not line.strip().startswith("#"):
        k, v = line.split("=", 1); env[k.strip()] = v.strip()

esntl, auth = env.get("SAFE182_ESNTL_ID", ""), env.get("SAFE182_AUTH_KEY", "")
if not esntl or not auth:
    raise SystemExit("[확인 필요] .env 에 SAFE182_ESNTL_ID, SAFE182_AUTH_KEY 를 넣어 주세요")

url = "https://www.safe182.go.kr/api/lcm/amberList.do"
data = urllib.parse.urlencode({"esntlId": esntl, "authKey": auth, "rowSize": 20, "page": 1}).encode()
try:
    raw = urllib.request.urlopen(urllib.request.Request(url, data=data, method="POST"), timeout=20).read().decode("utf-8")
except Exception as e:
    raise SystemExit(f"[실패] 호출 오류: {e}")

try:
    js = json.loads(raw)
except json.JSONDecodeError:
    raise SystemExit(f"[확인 필요] JSON이 아님. 앞부분: {raw[:300]}")

print("[OK] 응답 최상위 키:", list(js.keys()))
for k in ("result", "msg", "totalCount"):
    if k in js: print(f"     {k}:", js[k])
rows = js.get("list") or []
print(f"     이번 응답 {len(rows)}건")
if rows:
    print("     항목 이름:", list(rows[0].keys()))
    # 대상 구분 코드 분포 (아동/치매/장애 등) — 개인정보 아님
    for code_key in ("writngTrgetDscd", "trgetDscd", "target"):
        if code_key in rows[0]:
            from collections import Counter
            print(f"     {code_key} 분포:", dict(Counter(r.get(code_key) for r in rows)))
            break
