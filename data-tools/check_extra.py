"""추가 데이터 확인: 서울 생활인구 API, 소방청 화재발생정보 CSV
실행: conda activate farming → python check_extra.py
"""
import os, glob, json, urllib.request
from pathlib import Path
import pandas as pd

HERE = Path(__file__).parent
DL = Path(os.environ.get("RAW_DIR") or HERE.parent.parent / "다운로드 파일")
env = {}
for line in (HERE.parent / ".env").read_text(encoding="utf-8").splitlines():
    if "=" in line and not line.strip().startswith("#"):
        k, v = line.split("=", 1); env[k.strip()] = v.strip()

# 1) 서울 생활인구 (행정동 단위 내국인)
key = env.get("SEOUL_OPEN_KEY", "")
if not key:
    print("[확인 필요] 서울 생활인구: .env 에 SEOUL_OPEN_KEY 가 비어 있음")
else:
    url = f"http://openapi.seoul.go.kr:8088/{key}/json/SPOP_LOCAL_RESD_DONG/1/1000/"
    try:
        js = json.loads(urllib.request.urlopen(url, timeout=20).read().decode("utf-8"))
        body = js.get("SPOP_LOCAL_RESD_DONG")
        if not body:
            print("[확인 필요] 서울 생활인구 응답:", json.dumps(js, ensure_ascii=False)[:300])
        else:
            df = pd.DataFrame(body["row"])
            jung = df[df["ADSTRD_CODE_SE"].astype(str).str.startswith("1114")]
            old = [c for c in df.columns if any(a in c for a in ("F65T69", "F70T74", "F70T") ) or "F70" in c]
            print(f"[OK] 서울 생활인구: 전체 {body['list_total_count']:,}행, 이번 1,000행 중 중구 {len(jung)}행")
            print("     기준일:", df["STDR_DE_ID"].iloc[0], "/ 열 예시:", list(df.columns)[:8])
            print("     고령 관련 열:", old[:6])
    except Exception as e:
        print("[실패] 서울 생활인구:", e)

# 2) 소방청 화재발생정보 CSV
files = [f for f in glob.glob(str(DL / "**" / "*화재*.csv"), recursive=True)]
if not files:
    print("[확인 필요] 화재발생정보: '다운로드 파일' 폴더에 '화재'가 들어간 CSV가 없음")
for f in files:
    for enc in ("cp949", "utf-8-sig"):
        try:
            df = pd.read_csv(f, encoding=enc, low_memory=False); break
        except Exception:
            df = None
    if df is None:
        print("[실패] 읽기 실패:", f); continue
    mask = df.astype(str).apply(lambda r: r.str.contains("서울").any() and r.str.contains("중구").any(), axis=1)
    print(f"[OK] {Path(f).name}: 전체 {len(df):,}행, 서울 중구 {mask.sum():,}행")
    print("     열:", list(df.columns)[:15])

# 3) 소방청 지역별 화재피해 현황 API (동 단위 주소, 2019~2023)
import urllib.parse
dk = env.get("DATA_GO_KR_KEY", "")
base = "https://apis.data.go.kr/1661000/FireDamageStatus"
q = {"serviceKey": dk, "pageNo": 1, "numOfRows": 1000, "resultType": "json",
     "startYmd": "20230101", "endYmd": "20231231", "sidoNm": "서울특별시"}
ok = False
for op in ("/getOcByregionFpcnd",):
    url = base + op + "?" + urllib.parse.urlencode(q)
    try:
        raw = urllib.request.urlopen(url, timeout=20).read().decode("utf-8")
    except Exception as e:
        print(f"     {op or '(기본 주소)'}: {e}"); continue
    try:
        js = json.loads(raw)
    except Exception:
        print(f"     {op or '(기본 주소)'}: JSON 아님 → {raw[:150]}"); continue
    items = []
    def walk(o):
        if isinstance(o, list) and o and isinstance(o[0], dict): items.extend(o)
        elif isinstance(o, dict): [walk(v) for v in o.values()]
    walk(js)
    if not items:
        print(f"     {op or '(기본 주소)'}: 응답은 왔지만 항목 없음 → {raw[:200]}"); continue
    jung = [i for i in items if "중구" in json.dumps(i, ensure_ascii=False)]
    print(f"[OK] 화재피해 API ({op or '기본 주소'}): 2023 서울 {len(items)}건(이번 페이지), 그중 중구 {len(jung)}건")
    print("     항목 예시:", json.dumps(jung[0] if jung else items[0], ensure_ascii=False)[:400])
    ok = True; break
if not ok:
    print("[확인 필요] 화재피해 API: 아직 승인 전이거나 기능 주소가 다름")
