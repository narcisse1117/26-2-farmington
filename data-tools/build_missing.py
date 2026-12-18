"""
안전실종(계획서 표 8 ④) 비용·행정 칸에 쓰는 공공데이터를 static/data/missing.json 하나로 모은다.

  python data-tools/build_missing.py

- devices   배회감지기 복지용구 제품별 대여금액 (국민건강보험공단 복지용구 품목별 제품안내, CSV · 레포 밖 '다운로드 파일')
- cctv      서울 구별 통합관제센터 연계 CCTV 수 (행정안전부 지방정부 통합관제센터 CCTV 운영현황, 엑셀)
- users     구별 배회감지기 대여 이용자 수 (국민건강보험공단 시군구별 배회감지기 대여 이용자 현황, 오픈 API · 활용신청 필요)
- fingerprint  연도별 치매환자 지문 등 사전등록 접수 (경찰청, 오픈 API · 활용신청 필요)
오픈 API가 안 열렸으면(401) 같은 데이터셋의 CSV 파일 다운로드를 '다운로드 파일'에서 찾는다
(파일명에 '배회감지기…이용자' / '지문…사전등록'이 들어가면 됨). 둘 다 없으면 그 칸은 비워 두고 나머지만 저장한다.
"""
import glob
import json
import re
import urllib.parse
import urllib.request

import openpyxl

from build_layers import RAW, GU, env, read_csv_any, save

KEY = env.get("DATA_GO_KR_KEY", "")
ODKEY = urllib.parse.unquote(env.get("DATA_GO_KR_KEY2", "").strip()) or KEY   # odcloud(파일데이터 API) 활용신청이 승인된 계정의 키


def devices():
    path = glob.glob(str(RAW / "국민건강보험공단_복지용구 품목별 제품안내_*.csv"))
    if not path:
        print("[건너뜀] 복지용구 제품안내 CSV 없음")
        return [], None
    path = sorted(path)[-1]
    d = read_csv_any(path).fillna("")
    out = []
    for _, r in d.iterrows():
        if not str(r["품목명"]).startswith("배회감지기"):
            continue
        out.append({"item": r["품목명"], "product": r["제품명"], "code": r["제품코드"], "maker": r["업체명"], "how": r["제공방식"],
                    "rent": int(r["대여금액(원)"] or 0), "price": int(r["판매금액(원)"] or 0)})
    date = re.search(r"_(\d{8})\.csv$", path)
    src = "국민건강보험공단 복지용구 품목별 제품안내" + (f" ({date.group(1)[:4]}-{date.group(1)[4:6]}-{date.group(1)[6:]})" if date else "")
    return out, src


def cctv():
    path = glob.glob(str(RAW / "*통합관제센터 CCTV 운영현황*.xlsx"))
    if not path:
        print("[건너뜀] 통합관제센터 CCTV 엑셀 없음")
        return {}, None
    ws = openpyxl.load_workbook(path[0], read_only=True, data_only=True).worksheets[0]
    out = {}
    for r in ws.iter_rows(min_row=7, values_only=True):
        # 한 줄에 세 묶음 (연번, 시도, 시군구, CCTV). 시도는 첫 줄에만 있고 아래는 비어 있다 → 서울 묶음은 첫 열의 2~26번
        if r[0] is None:
            continue
        if isinstance(r[1], str) and r[1].strip() != "서울":
            break
        name, val = str(r[2]).replace(" ", "").replace("\n", ""), r[3]
        if name in GU and isinstance(val, (int, float)):
            out[name] = int(val)
    return out, "행정안전부 지방정부 통합관제센터 CCTV 운영현황 (2025-12-31)"


def odcloud(pk, uddi):
    if not ODKEY:
        return None
    u = f"https://api.odcloud.kr/api/{pk}/v1/{uddi}?" + urllib.parse.urlencode({"page": 1, "perPage": 2000, "serviceKey": ODKEY})
    try:
        return json.load(urllib.request.urlopen(u, timeout=30)).get("data", [])
    except Exception as e:  # noqa
        print(f"[건너뜀] 오픈 API {pk}: {getattr(e, 'code', e)} (활용신청 반영 전이면 나중에 다시)")
        return None


def from_csv(pattern):
    """오픈 API가 막히면 같은 데이터셋의 파일 다운로드(CSV)를 '다운로드 파일'에서 읽는다"""
    path = sorted(glob.glob(str(RAW / pattern)))
    if not path:
        return None
    d = read_csv_any(path[-1]).fillna("")
    print(f"[파일] {path[-1].split('/')[-1].split(chr(92))[-1]} {len(d)}줄")
    return [{k: (int(v) if isinstance(v, str) and v.strip().isdigit() else v) for k, v in r.items()} for r in d.to_dict("records")]


def users():
    rows = odcloud("15115160", "uddi:34e164bd-9197-4ed7-b5bc-b9daaebd6597") or from_csv("*배회감지기*이용자*.csv")
    if not rows:
        return {}, None
    print("[참고] 배회감지기 이용자 열:", list(rows[0].keys()))
    year = max(str(r.get("연도", "")) for r in rows)
    out = {}
    for r in rows:
        if str(r.get("연도")) != year or "서울" not in str(r.get("관리시도", "")):
            continue
        gu = str(r.get("관리시군구", "")).split()[-1] if str(r.get("관리시군구", "")).strip() else ""
        if gu not in GU:
            continue
        # 열: 1~5등급 · 인지지원등급 이용자 수 (장기요양 등급별) → 합계
        n = sum(int(v or 0) for k, v in r.items() if k.endswith("등급") and str(v).strip().lstrip("-").isdigit())
        g = out.setdefault(gu, {"total": 0})
        g["total"] += int(n)
        kind = str(r.get("복지용구품목명", ""))
        g[kind] = g.get(kind, 0) + int(n)
    return out, f"국민건강보험공단 시군구별 배회감지기 대여 이용자 현황 ({year})"


def fingerprint():
    rows = odcloud("15037740", "uddi:3063f96c-6a06-472f-a4a6-c688a154a15f") or from_csv("*지문*사전등록*.csv")
    if not rows:
        return [], None
    out = [{"year": int(r.get("연도")), "dementia": int(r.get("치매환자") or 0)} for r in rows if r.get("연도")]
    return sorted(out, key=lambda x: x["year"]), "경찰청 지문등 사전등록 접수 현황"


def main():
    dev, dev_src = devices()
    cc, cc_src = cctv()
    us, us_src = users()
    fp, fp_src = fingerprint()
    save("missing", {"title": "안전실종 비용·행정 자료", "source": dev_src or "",
                     "items": dev, "devicesSource": dev_src,
                     "cctv": cc, "cctvSource": cc_src,
                     "users": us, "usersSource": us_src,
                     "fingerprint": fp, "fingerprintSource": fp_src})
    print(f"  배회감지기 {len(dev)}개 · CCTV {len(cc)}개 구 · 이용자 {len(us)}개 구 · 지문 {len(fp)}년")


if __name__ == "__main__":
    main()
