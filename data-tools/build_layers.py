"""대시보드 지도 레이어 만들기 (서울 전체)

원본(다운로드 파일 폴더)과 공공 API를 읽어 가벼운 JSON으로 바꾼다.
결과: 레포 backend/src/main/resources/static/data/*.json 에 바로 씀 (서버가 /data/*.json 으로 줌)

실행 (PowerShell, conda activate farming)
    cd C:\\Dev\\Farming\\meonjeobom\\data-tools
    python build_layers.py            # 전부
    python build_layers.py geocode    # 주소→좌표만 (여러 번 돌려도 이어서 함)

- 키 값은 화면에 찍지 않는다.
- 주소→좌표는 카카오 로컬 API, 결과를 data-tools/.cache/geocode.json 에 모아 두고 다시 쓰지 않는다.
- 실종자 개인정보는 여기서 다루지 않는다 (건수는 서버가 실시간으로).
"""
import csv
import glob
import io
import json
import math
import os
import re
import sys
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from urllib.parse import unquote

try:
    sys.stdout.reconfigure(encoding="utf-8")
except Exception:
    pass

import pandas as pd
import requests

HERE = Path(__file__).resolve().parent
RAW = Path(os.environ.get("RAW_DIR") or HERE.parent.parent / "다운로드 파일")
OUT = HERE.parent / "backend" / "src" / "main" / "resources" / "static" / "data"
OUT.mkdir(exist_ok=True)
CACHE = HERE / ".cache" / "geocode.json"
CACHE.parent.mkdir(exist_ok=True)

env = {}
for line in (HERE.parent / ".env").read_text(encoding="utf-8").splitlines():
    if "=" in line and not line.strip().startswith("#"):
        k, v = line.split("=", 1)
        env[k.strip()] = v.strip().strip('"')
KEY = env.get("DATA_GO_KR_KEY", "")
KEY = unquote(KEY) if "%" in KEY else KEY
KAKAO = env.get("KAKAO_REST_KEY", "")
SHELTER_KEY = env.get("SAFETYDATA_SHELTER_KEY", "")

GU = ["종로구", "중구", "용산구", "성동구", "광진구", "동대문구", "중랑구", "성북구", "강북구", "도봉구",
      "노원구", "은평구", "서대문구", "마포구", "양천구", "강서구", "구로구", "금천구", "영등포구", "동작구",
      "관악구", "서초구", "강남구", "송파구", "강동구"]
# 도로교통공단 구 코드 (서울 11)
GU_CODE = dict(zip(GU, ["110", "140", "170", "200", "215", "230", "260", "290", "305", "320", "350", "380",
                        "410", "440", "470", "500", "530", "545", "560", "590", "620", "650", "680", "710", "740"]))


def read_csv_any(path, **kw):
    err = None
    for enc in ("utf-8-sig", "cp949", "euc-kr"):
        try:
            return pd.read_csv(path, encoding=enc, low_memory=False, **kw)
        except Exception as e:  # noqa
            err = e
    raise err


def gu_of(addr):
    for g in sorted(GU, key=len, reverse=True):
        if f" {g}" in f" {addr}" or addr.startswith(g):
            return g
    return None


def find_dicts(o, key):
    out = []
    if isinstance(o, dict):
        if key in o:
            out.append(o)
        for v in o.values():
            out += find_dicts(v, key)
    elif isinstance(o, list):
        for v in o:
            out += find_dicts(v, key)
    return out


def save(name, obj):
    p = OUT / f"{name}.json"
    p.write_text(json.dumps(obj, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    n = len(obj.get("items", obj.get("features", [])))
    print(f"[OK  ] {name}: {n}건, {p.stat().st_size/1024:.0f}KB")


def r5(x):
    return round(float(x), 5)


# ---------------------------------------------------------------------------
# 주소 → 좌표 (카카오)
# ---------------------------------------------------------------------------
cache = json.loads(CACHE.read_text(encoding="utf-8")) if CACHE.exists() else {}


def clean_addr(a):
    a = re.sub(r"\s+", " ", str(a)).strip()
    a = re.sub(r"\(.*?\)", "", a).strip()  # (구기동) 같은 괄호
    a = re.sub(r",.*$", "", a)  # 쉼표 뒤 상세
    return a


def kakao(addr, name=None):
    h = {"Authorization": f"KakaoAK {KAKAO}"}
    try:
        r = requests.get("https://dapi.kakao.com/v2/local/search/address.json", params={"query": addr}, headers=h, timeout=10)
        docs = r.json().get("documents", [])
        if docs:
            return [r5(docs[0]["y"]), r5(docs[0]["x"])]
        q = f"{addr.split(' ')[1] if len(addr.split(' ')) > 1 else ''} {name}" if name else addr
        r = requests.get("https://dapi.kakao.com/v2/local/search/keyword.json", params={"query": q}, headers=h, timeout=10)
        docs = r.json().get("documents", [])
        if docs:
            return [r5(docs[0]["y"]), r5(docs[0]["x"])]
    except Exception:
        return None
    return []  # 못 찾음 (다시 안 찾게 빈 값)


def geocode_all(pairs, budget_sec=150):
    """pairs: [(addr, name)] — 캐시에 없는 것만 찾는다. budget_sec 안에서 끊고 저장"""
    todo = [(a, n) for a, n in pairs if a and a not in cache]
    if not todo:
        return 0
    start = time.time()
    done = 0
    with ThreadPoolExecutor(8) as ex:
        for i in range(0, len(todo), 80):
            chunk = todo[i:i + 80]
            for (a, n), res in zip(chunk, ex.map(lambda p: kakao(*p), chunk)):
                if res is not None:
                    cache[a] = res
                    done += 1
            CACHE.write_text(json.dumps(cache, ensure_ascii=False), encoding="utf-8")
            if time.time() - start > budget_sec:
                break
    left = len([1 for a, _ in pairs if a and a not in cache])
    print(f"[..  ] 좌표 찾기: 이번 {done}건, 남은 {left}건")
    return left


# ---------------------------------------------------------------------------
# 원본 읽기
# ---------------------------------------------------------------------------
def src_119():
    f = sorted(glob.glob(str(RAW / "소방청_119안전센터*" / "*20260701*.csv")))[0]
    d = read_csv_any(f)
    d = d[d["주소"].astype(str).str.contains("서울")]
    return [dict(name=r["119안전센터명"], sub=r["소방서명"], addr=clean_addr(r["주소"]), tel=str(r["전화번호"])) for _, r in d.iterrows()]


def src_police():
    d = read_csv_any(sorted(glob.glob(str(RAW / "*지구대*.csv")))[0])
    d = d[d["시도청"] == "서울청"]
    return [dict(name=f'{r["관서명"]}{r["구분"]}', sub=r["경찰서"], addr=clean_addr(r["주소"])) for _, r in d.iterrows()]


def src_ltc():
    x = pd.read_excel(RAW / "국민건강보험공단_장기요양기관 시설별 현황_20260610.xlsx")
    x = x[x["시도코드"] == 11]
    return [dict(name=r["장기요양기관이름"], addr=clean_addr(r["기관별 상세주소"]), dong=r["시도 시군구 법정동명"]) for _, r in x.iterrows()]


def kind_ltc(name):
    if re.search(r"요양원|요양센터|실버타운|너싱", name):
        return "시설"
    if re.search(r"주야간|데이케어|주간보호", name):
        return "주야간보호"
    if re.search(r"간호", name):
        return "방문간호"
    return "재가·방문요양"


def with_coords(items):
    out, miss = [], 0
    for it in items:
        c = cache.get(it["addr"])
        if c:
            it = {**it, "lat": c[0], "lng": c[1], "gu": gu_of(it["addr"])}
            out.append(it)
        else:
            miss += 1
    return out, miss


# ---------------------------------------------------------------------------
# 레이어
# ---------------------------------------------------------------------------
def layer_dementia():
    d = read_csv_any(RAW / "치매센터" / "서울특별시_치매센터_통합.csv")
    items = [dict(name=r["치매센터명"], gu=r["자치구"], addr=r["소재지도로명주소"], tel=str(r["운영기관전화번호"]),
                  lat=r5(r["위도"]), lng=r5(r["경도"])) for _, r in d.iterrows() if not pd.isna(r["위도"])]
    save("dementia", {"title": "치매안심센터", "source": "전국치매센터표준데이터 (서울 25개 구)", "items": items})


def layer_geocoded(name, title, source, items, extra=None):
    ok, miss = with_coords(items)
    if extra:
        ok = [extra(i) for i in ok]
    for i in ok:
        i.pop("dong", None)
    save(name, {"title": title, "source": source, "items": ok, "missing": miss})


def layer_shelter():
    """한파쉼터 (안전데이터 DSSP-IF-10804) — 전국을 받아 서울만"""
    if not SHELTER_KEY:
        print("[SKIP] 한파쉼터: SAFETYDATA_SHELTER_KEY 없음")
        return
    url = "https://www.safetydata.go.kr/V2/api/DSSP-IF-10804"
    items, page, total = [], 1, None
    while True:
        r = requests.get(url, params={"serviceKey": SHELTER_KEY, "returnType": "json", "pageNo": page, "numOfRows": 1000}, timeout=60)
        js = r.json()
        body = js.get("body") or js.get("response", {}).get("body") or []
        rows = body if isinstance(body, list) else body.get("items", body.get("item", []))
        if total is None:
            total = int((js.get("totalCount") or (js.get("header") or {}).get("totalCount") or 0) or 0)
        if not rows:
            break
        for x in rows:
            addr = str(x.get("RONA_DADDR") or x.get("DADDR") or "")
            if "서울" not in addr[:6]:
                continue
            try:
                lat, lng = float(x.get("LAT")), float(x.get("LOT"))
            except (TypeError, ValueError):
                continue
            items.append(dict(name=x.get("REARE_NM"), addr=addr, gu=gu_of(addr), lat=r5(lat), lng=r5(lng),
                              cap=x.get("UTZTN_PSBLTY_TNOP"),
                              wkdy=f'{x.get("WKDY_OPER_BGNG_HR") or ""}-{x.get("WKDY_OPER_END_HR") or ""}',
                              wknd=f'{x.get("STDY_OPER_BGNG_HR") or ""}-{x.get("STDY_OPER_END_HR") or ""}',
                              year=x.get("YR")))
        page += 1
        if total and (page - 1) * 1000 >= total:
            break
        if page > 120:
            break
    # 같은 해만 (가장 최근 연도)
    years = sorted({str(i["year"]) for i in items if i.get("year")})
    if years:
        items = [i for i in items if str(i.get("year")) == years[-1]]
    save("shelter", {"title": "한파쉼터", "source": f"행정안전부 한파쉼터 (안전데이터, {years[-1] if years else ''})", "items": items})


def layer_er():
    """응급의료기관 위치 (서울). 실시간 병상은 서버 /api/map/live 가 따로 준다"""
    import xml.etree.ElementTree as ET
    url = "https://apis.data.go.kr/B552657/ErmctInfoInqireService/getEgytListInfoInqire"
    r = requests.get(url, params={"serviceKey": KEY, "Q0": "서울특별시", "pageNo": 1, "numOfRows": 200}, timeout=60)
    root = ET.fromstring(r.content)
    items = []
    for it in root.iter("item"):
        g = lambda k: (it.findtext(k) or "").strip()
        if not g("wgs84Lat"):
            continue
        items.append(dict(id=g("hpid"), name=g("dutyName"), addr=g("dutyAddr"), gu=gu_of(g("dutyAddr")),
                          tel=g("dutyTel3") or g("dutyTel1"), kind=g("dutyEmclsName"),
                          lat=r5(g("wgs84Lat")), lng=r5(g("wgs84Lon"))))
    save("er", {"title": "응급실", "source": "국립중앙의료원 전국 응급의료기관 정보", "items": items})


def layer_oldman():
    """보행노인 교통사고 다발지역 (구별, 최근 연도)"""
    url = "https://apis.data.go.kr/B552061/frequentzoneOldman/getRestFrequentzoneOldman"
    items, year_used = [], None
    for year in ("2025", "2024", "2023"):
        items = []
        for gu, code in GU_CODE.items():
            try:
                js = requests.get(url, params={"ServiceKey": KEY, "searchYearCd": year, "siDo": "11", "guGun": code,
                                               "type": "json", "numOfRows": 50, "pageNo": 1}, timeout=30).json()
            except Exception:
                continue
            rows = find_dicts(js, "spot_nm")
            for x in rows:
                items.append(dict(name=x.get("spot_nm"), gu=gu, lat=r5(x["la_crd"]), lng=r5(x["lo_crd"]),
                                  acc=x.get("occrrnc_cnt"), dead=x.get("dth_dnv_cnt"), hurt=x.get("se_dnv_cnt", 0)))
        if items:
            year_used = year
            break
    save("oldman_spots", {"title": "보행노인 사고 다발지역", "source": f"한국도로교통공단 ({year_used}년 기준)", "items": items})


# ---------------------------------------------------------------------------
# 행정동 경계 + 동별 값
# ---------------------------------------------------------------------------
def simplify(coords, tol=0.00012):
    """Douglas-Peucker (위경도 그대로)"""
    if len(coords) < 5:
        return coords

    def dp(pts):
        if len(pts) < 3:
            return pts
        (x1, y1), (x2, y2) = pts[0], pts[-1]
        dx, dy = x2 - x1, y2 - y1
        L = math.hypot(dx, dy) or 1e-12
        best, idx = 0, 0
        for i in range(1, len(pts) - 1):
            x0, y0 = pts[i]
            d = abs(dy * x0 - dx * y0 + x2 * y1 - y2 * x1) / L
            if d > best:
                best, idx = d, i
        if best > tol:
            return dp(pts[:idx + 1])[:-1] + dp(pts[idx:])
        return [pts[0], pts[-1]]

    out = dp(coords)
    return [[round(x, 5), round(y, 5)] for x, y in out] if len(out) >= 4 else [[round(x, 5), round(y, 5)] for x, y in coords]


def norm(dong):
    """정릉제1동 / 정릉1동, 종로1·2·3·4가동 / 종로1.2.3.4가동 을 같게"""
    return re.sub(r"제(?=\d)", "", str(dong).strip()).replace("·", ".").replace(" ", "")


def layer_dong():
    # 1) 경계 (vuski/admdongkor 최신판)
    api = requests.get("https://api.github.com/repos/vuski/admdongkor/contents/", timeout=30).json()
    vers = sorted([x["name"] for x in api if x["type"] == "dir" and x["name"].startswith("ver")])
    ver = vers[-1]
    files = requests.get(f"https://api.github.com/repos/vuski/admdongkor/contents/{ver}", timeout=30).json()
    gj_name = [x["name"] for x in files if x["name"].endswith(".geojson")][0]
    gj = requests.get(f"https://raw.githubusercontent.com/vuski/admdongkor/master/{ver}/{gj_name}", timeout=120).json()
    feats = [f for f in gj["features"] if str(f["properties"].get("sidonm", "")).startswith("서울")]

    # 2) 독거노인 (구, 동 이름)
    t = None
    for enc in ("utf-8-sig", "cp949"):
        try:
            t = (RAW / "독거노인+현황(연령별_동별)_20261213140321.csv").read_bytes().decode(enc)
            break
        except Exception:
            pass
    rows = list(csv.reader(io.StringIO(t)))
    head = rows[:4]
    alone = {}
    for r in rows[4:]:
        if len(r) < 4 or r[2] in ("소계", "합계", ""):
            continue
        try:
            alone[(r[1].strip(), norm(r[2]))] = int(str(r[3]).replace(",", ""))
        except ValueError:
            pass

    # 3) 10개 관심집단 (행정동코드 7자리, 성별·연령대별 행) → 65세 이상만 합침
    x = pd.read_excel(RAW / "2025.12월_10개 관심집단수.xlsx")
    old = x[x["연령대"] >= 65]
    solo = old.groupby("행정동코드")["1인가구수"].sum().to_dict()
    iso_col = "외출-커뮤니케이션이 모두 적은 집단(전체)"
    iso = old.groupby("행정동코드")[iso_col].sum().to_dict() if iso_col in x.columns else {}
    pop65 = old.groupby("행정동코드")["총인구"].sum().to_dict()

    out = []
    for f in feats:
        p = f["properties"]
        gu = p.get("sggnm")
        dong = p.get("adm_nm", "").split(" ")[-1]
        geom = f["geometry"]
        polys = geom["coordinates"] if geom["type"] == "MultiPolygon" else [geom["coordinates"]]
        polys = [[simplify(ring) for ring in poly[:1]] for poly in polys]
        code7 = p.get("adm_cd")
        val_alone = alone.get((gu, norm(dong)))
        k = int(str(code7)[:7]) if code7 and str(code7).isdigit() else None
        num = lambda d: (round(float(d[k])) if k in d and not pd.isna(d[k]) else None)
        out.append({"type": "Feature",
                    "properties": {"gu": gu, "dong": dong, "code": code7,
                                   "alone": val_alone, "pop65": num(pop65),
                                   "solo65": num(solo), "iso65": num(iso)},
                    "geometry": {"type": "MultiPolygon", "coordinates": polys}})
    matched = sum(1 for f in out if f["properties"]["alone"] is not None)
    matched2 = sum(1 for f in out if f["properties"]["solo65"] is not None)
    print(f"[..  ] 행정동 {len(out)}개 (경계 {ver}), 독거노인 맞춘 동 {matched}개, 관심집단 맞춘 동 {matched2}개")
    p = OUT / "dong.json"
    p.write_text(json.dumps({"type": "FeatureCollection", "source": f"행정동 경계 vuski/admdongkor {ver}; 독거노인 현황(서울 열린데이터광장); 10개 관심집단수(서울 시민생활데이터)",
                             "features": out}, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print(f"[OK  ] dong: {len(out)}개, {p.stat().st_size/1024:.0f}KB")


# ---------------------------------------------------------------------------
def main():
    mode = sys.argv[1] if len(sys.argv) > 1 else "all"
    s119, police, ltc = src_119(), src_police(), src_ltc()
    pairs = [(i["addr"], i["name"]) for i in s119 + police + ltc]
    left = geocode_all(pairs)
    if mode == "geocode":
        return
    if left:
        print(f"[확인] 좌표 못 찾은 주소가 {left}건 남음 — 'python build_layers.py geocode' 를 한 번 더 돌리면 이어서 함")
    layer_dementia()
    layer_geocoded("fire119", "119안전센터", "소방청 119안전센터 현황 (2026-07-01)", s119)
    layer_geocoded("police", "지구대·파출소", "경찰청 전국 지구대·파출소 주소 현황 (2025-12-31)", police)
    layer_geocoded("ltc", "장기요양기관", "국민건강보험공단 장기요양기관 시설별 현황 (2026-06-10)", ltc,
                   extra=lambda i: {**i, "kind": kind_ltc(i["name"])})
    for fn in (layer_er, layer_oldman, layer_shelter, layer_dong):
        try:
            fn()
        except Exception as e:
            print(f"[FAIL] {fn.__name__}: {type(e).__name__} {str(e)[:150]}")


if __name__ == "__main__":
    main()
