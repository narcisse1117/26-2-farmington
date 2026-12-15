"""
먼저봄 데이터 확인 스크립트

하는 일
1. 공공데이터포털 API 5개가 받은 키로 실제 응답하는지 확인
2. 카카오 REST 키로 주소 -> 좌표 변환이 되는지 확인
3. 다운로드한 파일 6개를 읽어서 중구 데이터만 뽑아 봄
4. 결과를 out/report.txt 와 out/map.html(중구 확인용 지도)로 저장

실행 (PowerShell)
    conda activate farming
    pip install requests python-dotenv folium
    cd C:\\Dev\\Farming\\meonjeobom\\data-tools
    python check_data.py
"""
import json
import os
import subprocess
import sys
import datetime as dt
import xml.etree.ElementTree as ET
from pathlib import Path

try:
    sys.stdout.reconfigure(encoding="utf-8")
except Exception:
    pass

import requests
import pandas as pd
import geopandas as gpd
import folium
from dotenv import load_dotenv

BASE = Path(__file__).resolve().parent
DATA = Path(os.environ.get("RAW_DIR") or BASE.parent.parent / "다운로드 파일")
OUT = BASE / "out"
OUT.mkdir(exist_ok=True)

load_dotenv(BASE.parent / ".env")
KEY = (os.getenv("DATA_GO_KR_KEY") or "").strip()
KAKAO = (os.getenv("KAKAO_REST_KEY") or "").strip()

KST = dt.timezone(dt.timedelta(hours=9))
NOW = dt.datetime.now(KST)
TODAY = NOW.strftime("%Y%m%d")

# 서울 중구 대략 범위 (경도/위도)
JUNG_BBOX = (126.961, 37.543, 127.027, 37.572)

results = []


def log(status, name, msg):
    results.append((status, name, msg))
    print(f"[{status:4}] {name}: {msg}")


def get_json(url, params, headers=None):
    r = requests.get(url, params=params, headers=headers, timeout=20)
    r.raise_for_status()
    return r.json()


def find_dicts(obj, key):
    """중첩된 JSON 안에서 key를 가진 dict 목록을 찾음 (응답 구조가 API마다 달라서)."""
    found = []
    if isinstance(obj, dict):
        if key in obj:
            found.append(obj)
        for v in obj.values():
            found.extend(find_dicts(v, key))
    elif isinstance(obj, list):
        for v in obj:
            found.extend(find_dicts(v, key))
    return found


def result_code(js):
    hdr = find_dicts(js, "resultCode")
    return str(hdr[0]["resultCode"]) if hdr else None


def read_csv_any(path, **kw):
    for enc in ("utf-8-sig", "cp949", "euc-kr"):
        try:
            return pd.read_csv(path, encoding=enc, **kw)
        except UnicodeDecodeError:
            continue
    raise ValueError(f"인코딩을 알 수 없음: {path}")


def first(paths):
    paths = sorted(paths)
    return paths[-1] if paths else None


# ---------------------------------------------------------------------------
# 1. 공공데이터포털 API
# ---------------------------------------------------------------------------
er_info = None          # 응급실 실시간 정보
oldman_spots = []       # 보행노인 사고다발지역


def check_apis():
    global er_info, oldman_spots
    if not KEY:
        log("FAIL", "공공데이터포털 키", ".env 에 DATA_GO_KR_KEY 가 없음")
        return

    # 1-1 응급실 실시간 가용병상 (XML만 제공)
    name = "응급실 실시간 가용병상"
    try:
        r = requests.get(
            "https://apis.data.go.kr/B552657/ErmctInfoInqireService/getEmrrmRltmUsefulSckbdInfoInqire",
            params={"serviceKey": KEY, "STAGE1": "서울특별시", "STAGE2": "중구",
                    "pageNo": 1, "numOfRows": 10},
            timeout=20,
        )
        root = ET.fromstring(r.content)
        code = root.findtext(".//resultCode")
        items = root.findall(".//item")
        if code == "00" and items:
            it = items[0]
            er_info = {
                "name": it.findtext("dutyName"),
                "hvec": it.findtext("hvec"),
                "time": it.findtext("hvidate"),
                "tel": it.findtext("dutyTel3"),
            }
            log("OK", name, f"{er_info['name']} 응급실 가용병상 {er_info['hvec']}개 "
                            f"(기준 {er_info['time']})")
        else:
            log("FAIL", name, f"resultCode={code}, 응답: {r.text[:200]}")
    except Exception as e:
        log("FAIL", name, repr(e))

    # 1-2 기상특보 (최근 7일 서울 특보 목록 + 현재 특보현황)
    name = "기상특보"
    base = "https://apis.data.go.kr/1360000/WthrWrnInfoService"
    try:
        js = get_json(f"{base}/getWthrWrnList", {
            "serviceKey": KEY, "pageNo": 1, "numOfRows": 20, "dataType": "JSON",
            "stnId": 109,
            "fromTmFc": (NOW - dt.timedelta(days=6)).strftime("%Y%m%d"),
            "toTmFc": TODAY,
        })
        code = result_code(js)
        if code == "00":
            titles = [d.get("title", "") for d in find_dicts(js, "title")]
            log("OK", name, f"최근 7일 서울 특보 {len(titles)}건. 예: {titles[:2]}")
        elif code == "03":
            log("OK", name, "키 정상. 최근 7일 서울 특보 없음 (NO_DATA)")
        else:
            log("FAIL", name, f"resultCode={code}: {json.dumps(js, ensure_ascii=False)[:200]}")
    except Exception as e:
        log("FAIL", name, repr(e))

    # 1-3 단기예보 - 초단기실황 (중구 격자 60,127)
    name = "단기예보(초단기실황)"
    try:
        t = NOW - dt.timedelta(minutes=45)
        js = get_json("https://apis.data.go.kr/1360000/VilageFcstInfoService_2.0/getUltraSrtNcst", {
            "serviceKey": KEY, "pageNo": 1, "numOfRows": 20, "dataType": "JSON",
            "base_date": t.strftime("%Y%m%d"), "base_time": t.strftime("%H00"),
            "nx": 60, "ny": 127,
        })
        code = result_code(js)
        vals = {d["category"]: d.get("obsrValue") for d in find_dicts(js, "category")}
        if code == "00" and vals:
            log("OK", name, f"중구 현재 기온 {vals.get('T1H')}℃, 습도 {vals.get('REH')}%, "
                            f"풍속 {vals.get('WSD')}m/s (기준 {t.strftime('%H')}시)")
        else:
            log("FAIL", name, f"resultCode={code}: {json.dumps(js, ensure_ascii=False)[:200]}")
    except Exception as e:
        log("FAIL", name, repr(e))

    # 1-4 영향예보 (한파 위험수준). 기능 이름이 문서에 영문으로 안 나와서 후보를 차례로 시도
    name = "영향예보(한파)"
    base = "https://apis.data.go.kr/1360000/ImpactInfoServiceV2"
    tried = []
    done = False
    for op in ("getCWImpactValueV2", "getCWImpactValue", "getColdWaveImpactValue"):
        try:
            r = requests.get(f"{base}/{op}", params={
                "serviceKey": KEY, "pageNo": 1, "numOfRows": 200, "dataType": "JSON",
                "tm": TODAY, "efSn": 3,
            }, timeout=20)
            tried.append(f"{op}:{r.status_code}")
            if r.status_code != 200:
                continue
            try:
                js = r.json()
            except ValueError:
                continue
            code = result_code(js)
            if code == "00":
                rows = find_dicts(js, "regId")
                seoul = [d for d in rows if "서울" in str(d.get("regName", ""))]
                sample = [(d.get("regName"), d.get("clsfc"), d.get("value")) for d in seoul[:3]]
                log("OK", name, f"기능 이름 {op}. 전체 {len(rows)}건, 서울 {len(seoul)}건. 예: {sample}")
                done = True
                break
            if code == "03":
                log("OK", name, f"기능 이름 {op}. 키 정상, 오늘 발표된 한파 영향예보 없음 (NO_DATA)")
                done = True
                break
            tried[-1] += f"(code {code})"
        except Exception as e:
            tried.append(f"{op}:{e!r}")
    if not done:
        log("WARN", name, "기능 이름 확인 필요. 시도 결과: " + ", ".join(tried))

    # 1-5 보행노인 교통사고 다발지역 (서울 11, 중구 140). 최근 연도부터 시도
    name = "보행노인 사고다발지역"
    try:
        found_year = None
        for year in range(NOW.year - 1, NOW.year - 5, -1):
            js = get_json("https://apis.data.go.kr/B552061/frequentzoneOldman/getRestFrequentzoneOldman", {
                "ServiceKey": KEY, "searchYearCd": year, "siDo": 11, "guGun": 140,
                "type": "json", "numOfRows": 50, "pageNo": 1,
            })
            spots = find_dicts(js, "spot_nm")
            if spots:
                oldman_spots = spots
                found_year = year
                break
            code = result_code(js)
            if code not in ("00", "03", None):
                log("FAIL", name, f"resultCode={code}: {json.dumps(js, ensure_ascii=False)[:200]}")
                break
        if found_year:
            names = [s.get("spot_nm") for s in oldman_spots[:3]]
            log("OK", name, f"{found_year}년 기준 중구 {len(oldman_spots)}곳. 예: {names}")
        elif not any(r[1] == name for r in results):
            log("WARN", name, "키는 응답했지만 최근 4년 중구 데이터가 없음")
    except Exception as e:
        log("FAIL", name, repr(e))


# ---------------------------------------------------------------------------
# 2. 카카오 주소 -> 좌표
# ---------------------------------------------------------------------------
_geo_cache_path = OUT / "geocode_cache.json"
_geo_cache = json.loads(_geo_cache_path.read_text(encoding="utf-8")) if _geo_cache_path.exists() else {}


def geocode(query):
    if query in _geo_cache:
        return _geo_cache[query]
    if not KAKAO:
        return None
    headers = {"Authorization": f"KakaoAK {KAKAO}"}
    latlon = None
    for url in ("https://dapi.kakao.com/v2/local/search/address.json",
                "https://dapi.kakao.com/v2/local/search/keyword.json"):
        r = requests.get(url, params={"query": query}, headers=headers, timeout=10)
        if r.status_code != 200:
            raise RuntimeError(f"카카오 {r.status_code}: {r.text[:200]}")
        docs = r.json().get("documents", [])
        if docs:
            latlon = (float(docs[0]["y"]), float(docs[0]["x"]))
            break
    _geo_cache[query] = latlon
    return latlon


def check_kakao():
    name = "카카오 주소→좌표"
    if not KAKAO:
        log("FAIL", name, ".env 에 KAKAO_REST_KEY 가 없음")
        return False
    try:
        p = geocode("서울특별시 중구 세종대로 110")
        if p:
            log("OK", name, f"서울시청 → 위도 {p[0]:.5f}, 경도 {p[1]:.5f}")
            return True
        log("FAIL", name, "결과 없음")
    except Exception as e:
        msg = str(e)
        if "OPEN_MAP_AND_LOCAL" in msg or "disabled" in msg:
            msg += "  → 카카오 개발자센터 앱 설정에서 '카카오맵' 사용을 켜야 함"
        log("FAIL", name, msg)
    return False


# ---------------------------------------------------------------------------
# 3. 다운로드 파일
# ---------------------------------------------------------------------------
def check_files():
    out = {}

    # 3-1 독거노인 현황(동별)
    name = "독거노인 현황(동별)"
    try:
        f = first(DATA.glob("독거노인*.csv"))
        df = read_csv_any(f, header=None, skiprows=4)
        jung = df[(df[1] == "중구") & (df[2] != "소계")][[2, 3, 4, 5]]
        jung.columns = ["동", "독거노인", "65_79세", "80세이상"]
        jung["독거노인"] = pd.to_numeric(jung["독거노인"], errors="coerce")
        out["dong_elderly"] = dict(zip(jung["동"], jung["독거노인"]))
        top = jung.sort_values("독거노인", ascending=False).head(3)
        log("OK", name, f"중구 {len(jung)}개 동, 합계 {int(jung['독거노인'].sum())}명. "
                        f"상위: {list(zip(top['동'], top['독거노인'].astype(int)))}")
    except Exception as e:
        log("FAIL", name, repr(e))

    # 3-2 서울 시민생활 데이터 (행정동단위 10개 관심집단수)
    name = "시민생활 데이터"
    try:
        f = first(DATA.glob("*관심집단*.xlsx"))
        df = pd.read_excel(f)
        cols = list(df.columns)
        gu_col = next((c for c in cols if "자치구" in str(c)), None)
        one_col = next((c for c in cols if "1인가구" in str(c)), None)
        age_col = next((c for c in cols if "연령" in str(c)), None)
        if gu_col and one_col:
            jung = df[df[gu_col].astype(str).str.contains("중구")]
            if age_col is not None:
                age = pd.to_numeric(jung[age_col].astype(str).str.extract(r"(\d+)")[0], errors="coerce")
                jung = jung[age >= 65]
            total = pd.to_numeric(jung[one_col], errors="coerce").sum()
            log("OK", name, f"중구 65세 이상 1인가구(추정) {total:,.0f}. 열 {len(cols)}개 확인")
        else:
            log("WARN", name, f"열 이름이 예상과 다름. 열 목록: {cols[:15]}")
    except Exception as e:
        log("FAIL", name, repr(e))

    # 3-3 119안전센터
    name = "119안전센터"
    try:
        f = first((DATA).glob("소방청_119안전센터*/*20260701*.csv")) or \
            first((DATA).glob("소방청_119안전센터*/*.csv"))
        df = read_csv_any(f)
        addr_col = next(c for c in df.columns if "주소" in str(c))
        name_col = next((c for c in df.columns if "센터" in str(c) and "주소" not in str(c)), df.columns[0])
        jung = df[df[addr_col].astype(str).str.contains("서울") &
                  df[addr_col].astype(str).str.contains("중구")]
        out["fire"] = list(zip(jung[name_col].astype(str), jung[addr_col].astype(str)))
        log("OK", name, f"서울 중구 {len(jung)}곳: {[n for n, _ in out['fire']][:5]}")
    except Exception as e:
        log("FAIL", name, repr(e))

    # 3-4 지구대·파출소
    name = "지구대·파출소"
    try:
        f = first(DATA.glob("*지구대*.csv"))
        df = read_csv_any(f)
        addr_col = next(c for c in df.columns if "주소" in str(c))
        name_col = next((c for c in df.columns if "관서" in str(c)), df.columns[2])
        jung = df[df[addr_col].astype(str).str.contains("서울") &
                  df[addr_col].astype(str).str.contains("중구")]
        out["police"] = list(zip(jung[name_col].astype(str), jung[addr_col].astype(str)))
        log("OK", name, f"서울 중구 {len(jung)}곳: {[n for n, _ in out['police']][:5]}")
    except Exception as e:
        log("FAIL", name, repr(e))

    # 3-5 사업안내 PDF
    name = "응급안전안심 사업안내 PDF"
    f = first(DATA.glob("*응급안전안심*.pdf"))
    if f:
        log("OK", name, f"{f.name} ({f.stat().st_size / 1e6:.1f}MB)")
    else:
        log("FAIL", name, "파일 없음")

    return out


# ---------------------------------------------------------------------------
# 4. 행정동 경계 + 건물
# ---------------------------------------------------------------------------
def load_dong():
    name = "행정동 경계(admdongkor)"
    path = OUT / "jung_dong.geojson"
    try:
        if not path.exists():
            url = ("https://raw.githubusercontent.com/vuski/admdongkor/master/"
                   "ver20261001/HangJeongDong_ver20261001.geojson")
            print("  행정동 경계 다운로드 중 (약 35MB)...")
            allg = gpd.read_file(url)
            jung = allg[(allg["sidonm"] == "서울특별시") & (allg["sggnm"] == "중구")]
            jung.to_file(path, driver="GeoJSON")
        jung = gpd.read_file(path)
        jung["dong"] = jung["adm_nm"].str.split().str[-1]
        log("OK", name, f"중구 {len(jung)}개 동")
        return jung
    except Exception as e:
        log("FAIL", name, repr(e))
        return None


def load_buildings(dong):
    name = "GIS건물통합정보(중구 잘라내기)"
    bbox_path = OUT / "jung_buildings_bbox.geojson"
    path = OUT / "jung_buildings.geojson"
    try:
        shp = first(DATA.glob("AL_D010_11_*/*.shp"))
        if not path.exists():
            if not bbox_path.exists():
                print("  서울 건물 파일에서 중구 범위만 잘라내는 중 (몇 분 걸릴 수 있음)...")
                cmd = ["ogr2ogr", "-f", "GeoJSON", "-t_srs", "EPSG:4326",
                       "-spat", *map(str, JUNG_BBOX), "-spat_srs", "EPSG:4326",
                       "--config", "SHAPE_ENCODING", "CP949",
                       str(bbox_path), str(shp)]
                subprocess.run(cmd, check=True)
            b = gpd.read_file(bbox_path)
            if dong is not None:
                b = b[b.geometry.representative_point().within(dong.union_all())]
            b.to_file(path, driver="GeoJSON")
        b = gpd.read_file(path)
        cols = [c for c in b.columns if c != "geometry"]
        floors = pd.to_numeric(b["A26"], errors="coerce") if "A26" in b.columns else None
        height = pd.to_numeric(b["A16"], errors="coerce") if "A16" in b.columns else None
        msg = f"중구 건물 {len(b):,}동. 열: {cols[:12]}"
        if floors is not None:
            msg += f" / 층수(A26) 채워진 비율 {floors.notna().mean():.0%}, 최대 {floors.max():.0f}층"
        if height is not None:
            msg += f" / 높이(A16) 채워진 비율 {(height > 0).mean():.0%}"
        log("OK", name, msg + f" / 파일 {path.stat().st_size / 1e6:.1f}MB")
        return b
    except FileNotFoundError:
        log("FAIL", name, "ogr2ogr 를 못 찾음. 'conda activate farming' 후 실행했는지 확인")
    except Exception as e:
        log("FAIL", name, repr(e))
    return None


# ---------------------------------------------------------------------------
# 5. 확인용 지도
# ---------------------------------------------------------------------------
def make_map(dong, buildings, files, kakao_ok):
    m = folium.Map(location=[37.5600, 126.9970], zoom_start=14, tiles=None)
    folium.TileLayer(
        tiles="https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/{z}/{y}/{x}",
        attr="Esri, HERE, Garmin, OpenStreetMap contributors",
        name="배경지도(Esri 다크)", max_zoom=16,
    ).add_to(m)

    if buildings is not None and len(buildings):
        b = buildings.copy()
        b["geometry"] = b.geometry.simplify(0.00001)
        b["floors"] = pd.to_numeric(b["A26"], errors="coerce").fillna(1) if "A26" in b.columns else 1
        b = b[["floors", "geometry"]]

        def bstyle(feat):
            f = feat["properties"]["floors"] or 1
            color = "#38BDF8" if f >= 10 else "#64748B" if f >= 4 else "#334155"
            return {"color": color, "weight": 0.3, "fillColor": color, "fillOpacity": 0.6}

        folium.GeoJson(b, name="건물(층수별 색)", style_function=bstyle).add_to(m)

    if dong is not None:
        counts = files.get("dong_elderly", {})
        d = dong[["dong", "geometry"]].copy()
        d["elderly"] = d["dong"].map(counts).fillna(0).astype(int)
        mx = max(d["elderly"].max(), 1)

        def dstyle(feat):
            v = feat["properties"]["elderly"] / mx
            return {"color": "#FB923C", "weight": 1.5, "fillColor": "#FB923C",
                    "fillOpacity": 0.05 + 0.35 * v}

        folium.GeoJson(d, name="행정동(독거노인 수)", style_function=dstyle,
                       tooltip=folium.GeoJsonTooltip(fields=["dong", "elderly"],
                                                     aliases=["동", "독거노인(명)"])).add_to(m)

    for s in oldman_spots:
        try:
            geom = json.loads(s["geom_json"]) if s.get("geom_json") else None
            if geom:
                folium.GeoJson(geom, style_function=lambda _: {"color": "#EF4444", "weight": 2,
                                                               "fillOpacity": 0.3}).add_to(m)
            folium.CircleMarker([float(s["la_crd"]), float(s["lo_crd"])], radius=5, color="#EF4444",
                                fill=True, tooltip=f"보행노인 사고다발: {s.get('spot_nm')} "
                                                   f"(사고 {s.get('occrrnc_cnt')}건)").add_to(m)
        except Exception:
            pass

    if kakao_ok:
        for label, color, rows in (("119안전센터", "red", files.get("fire", [])),
                                   ("지구대·파출소", "blue", files.get("police", []))):
            for nm, addr in rows:
                try:
                    p = geocode(addr)
                    if p:
                        folium.Marker(p, tooltip=f"{label}: {nm}",
                                      icon=folium.Icon(color=color, icon="info-sign")).add_to(m)
                except Exception:
                    pass
        if er_info:
            p = geocode(er_info["name"])
            if p:
                folium.Marker(p, tooltip=f"응급실 {er_info['name']}: 가용병상 {er_info['hvec']}개 "
                                         f"(기준 {er_info['time']})",
                              icon=folium.Icon(color="green", icon="plus")).add_to(m)
        _geo_cache_path.write_text(json.dumps(_geo_cache, ensure_ascii=False), encoding="utf-8")

    folium.LayerControl().add_to(m)
    path = OUT / "map.html"
    m.save(str(path))
    log("OK", "확인용 지도", str(path))


def main():
    print(f"먼저봄 데이터 확인 시작: {NOW:%Y-%m-%d %H:%M} (KST)\n")
    print("== 1. 공공데이터포털 API ==")
    check_apis()
    print("\n== 2. 카카오 ==")
    kakao_ok = check_kakao()
    print("\n== 3. 다운로드 파일 ==")
    files = check_files()
    print("\n== 4. 지도 재료 ==")
    dong = load_dong()
    buildings = load_buildings(dong)
    print("\n== 5. 확인용 지도 ==")
    try:
        make_map(dong, buildings, files, kakao_ok)
    except Exception as e:
        log("FAIL", "확인용 지도", repr(e))

    n_ok = sum(r[0] == "OK" for r in results)
    n_bad = [r for r in results if r[0] != "OK"]
    summary = f"\n결과: 성공 {n_ok}개, 확인 필요 {len(n_bad)}개"
    print(summary)
    for s, n, msg in n_bad:
        print(f"  - [{s}] {n}: {msg}")
    (OUT / "report.txt").write_text(
        "\n".join(f"[{s}] {n}: {msg}" for s, n, msg in results) + summary, encoding="utf-8")


if __name__ == "__main__":
    main()
