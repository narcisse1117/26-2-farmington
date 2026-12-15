"""오늘 승인된 API 한 번에 확인
실행 (PowerShell)
    cd C:\\Dev\\Farming\\meonjeobom\\data-tools
    python check_new_apis.py

- 키 값은 화면에 찍지 않는다.
- 실종검색은 개인정보가 오므로 건수와 항목 이름만 찍는다.
- 공공데이터포털은 승인 후 키가 먹기까지 1~2시간 걸릴 수 있다 (코드 30 / Unauthorized 가 그 경우).
"""
import json
import os
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

try:
    sys.stdout.reconfigure(encoding="utf-8")
except Exception:
    pass

import requests

HERE = Path(__file__).resolve().parent
env = {}
for line in (HERE.parent / ".env").read_text(encoding="utf-8").splitlines():
    if "=" in line and not line.strip().startswith("#"):
        k, v = line.split("=", 1)
        env[k.strip()] = v.strip().strip('"')

KEY = env.get("DATA_GO_KR_KEY", "")
if "%" in KEY:  # 인코딩 키를 넣었으면 풀어서 쓴다 (requests 가 다시 인코딩함)
    from urllib.parse import unquote
    KEY = unquote(KEY)



def parse(text):
    """JSON 이면 dict, XML 이면 Element, 아니면 None"""
    t = text.strip()
    if t.startswith("{") or t.startswith("["):
        try:
            return json.loads(t)
        except Exception:
            return None
    if t.startswith("<"):
        try:
            return ET.fromstring(t)
        except Exception:
            return None
    return None


def first_items_json(js):
    """JSON 안에서 가장 그럴듯한 목록(list of dict)과 totalCount 를 찾는다"""
    best, total = None, None

    def walk(o):
        nonlocal best, total
        if isinstance(o, dict):
            for k, v in o.items():
                if k.lower() in ("totalcount", "total_count", "list_total_count") and total is None:
                    total = v
                walk(v)
        elif isinstance(o, list):
            if o and isinstance(o[0], dict) and (best is None or len(o) > len(best)):
                best = o
            for v in o:
                walk(v)

    walk(js)
    return best or [], total


def summarize(name, r):
    text = r.content.decode("utf-8", errors="replace")
    doc = parse(text)
    low = text[:600]
    # 흔한 에러 신호
    for sig, why in [
        ("SERVICE_KEY_IS_NOT_REGISTERED", "키가 아직 안 먹음 (승인 직후면 1~2시간 뒤 다시)"),
        ("Unauthorized", "키가 아직 안 먹음 (승인 직후면 1~2시간 뒤 다시)"),
        ("SERVICE_ACCESS_DENIED", "활용신청 승인 상태 확인"),
        ("Forbidden", "활용신청 승인 상태 확인"),
        ("NO_OPENAPI_SERVICE", "주소(오퍼레이션) 틀림"),
        ("API not found", "주소(오퍼레이션) 틀림"),
        ("INVALID_REQUEST_PARAMETER", "파라미터 틀림"),
    ]:
        if sig in low:
            return "FAIL", why

    if r.status_code == 404:
        return "FAIL", "주소(오퍼레이션) 틀림 (404)"
    if r.status_code >= 400:
        return "FAIL", f"HTTP {r.status_code} / 앞부분: {low[:150]!r}"
    if doc is None:
        return "FAIL", f"JSON/XML 아님 / 앞부분: {low[:150]!r}"

    if isinstance(doc, ET.Element):
        code = doc.findtext(".//resultCode")
        msg = doc.findtext(".//resultMsg")
        if code and code not in ("0", "00", "0000", "INFO-000"):
            return "FAIL", f"resultCode {code} {msg}"
        total = doc.findtext(".//totalCount")
        items = doc.findall(".//item") or doc.findall(".//servList")
        fields = [c.tag for c in items[0]] if items else []
        return "OK", f"전체 {total}건, 이번 {len(items)}건 / 항목: {fields[:25]}"

    items, total = first_items_json(doc)
    hdr = {}
    if isinstance(doc, dict):
        hdr = doc.get("response", {}).get("header", {}) if isinstance(doc.get("response"), dict) else doc.get("header", {}) or {}
    code = (hdr or {}).get("resultCode")
    if code and str(code) not in ("00", "0000"):
        return "FAIL", f"resultCode {code} {(hdr or {}).get('resultMsg')}"
    fields = list(items[0].keys()) if items else []
    return "OK", f"전체 {total}건, 이번 {len(items)}건 / 항목: {fields[:25]}"


def try_api(name, urls, params, extra_note=""):
    if not params.get("serviceKey") and not params.get("ServiceKey"):
        print(f"[SKIP] {name}: 키가 .env 에 없음")
        return
    last = None
    for u in urls:
        try:
            r = requests.get(u, params=params, timeout=60)
        except Exception as e:
            last = ("FAIL", f"호출 오류 {type(e).__name__}")
            continue
        status, msg = summarize(name, r)
        last = (status, msg)
        if status == "OK" or "주소" not in msg:
            short = u.split("?")[0].replace("https://", "")
            print(f"[{status:4}] {name}: {msg}\n        주소: {short}")
            if extra_note and status == "OK":
                print(f"        {extra_note}")
            return
    print(f"[{last[0]:4}] {name}: {last[1]} (후보 주소 {len(urls)}개 모두 실패)")


DG = "https://apis.data.go.kr"

# 1. 심평원 병원정보 (서울 병원 기본목록)
try_api("심평원 병원정보", [f"{DG}/B551182/hospInfoServicev2/getHospBasisList"],
        {"serviceKey": KEY, "pageNo": 1, "numOfRows": 3, "sidoCd": "110000", "_type": "json"})

# 2. 식약처 DUR 노인주의
try_api("DUR 노인주의", [f"{DG}/1471000/DURPrdlstInfoService03/{op}" for op in
                        ("getOdsnAtentInfoList03", "getOdsnAtentInfoList02", "getOdsnAtentInfoList")],
        {"serviceKey": KEY, "pageNo": 1, "numOfRows": 3, "type": "json", "typeName": "노인주의"})

# 3. 국립중앙의료원 응급실 실시간 가용병상 (서울)
try_api("응급실 실시간 병상(서울)", [f"{DG}/B552657/ErmctInfoInqireService/getEmrrmRltmUsefulSckbdInfoInqire"],
        {"serviceKey": KEY, "STAGE1": "서울특별시", "pageNo": 1, "numOfRows": 100})

# 4. 사회보장정보원 중앙부처복지서비스 (노년)
try_api("중앙부처복지서비스(노년)", [
    f"{DG}/B554287/NationalWelfareInformationsV001/NationalWelfarelistV001",
    f"{DG}/B554287/NationalWelfareInformations/NationalWelfarelist",
], {"serviceKey": KEY, "callTp": "L", "pageNo": 1, "numOfRows": 5, "srchKeyCode": "001", "lifeArray": "006"})

# 5. 금융위 생명보험가입정보 — 오퍼레이션 이름은 .env 의 LIFE_INSU_OP 로 받는다
life_op = env.get("LIFE_INSU_OP", "getLifeInsuJoinStatus")
if life_op:
    try_api("생명보험가입정보", [f"{DG}/1160100/service/GetFPLifeInsuJoinInfoService/{life_op}"],
            {"serviceKey": KEY, "pageNo": 1, "numOfRows": 5, "resultType": "json"})
else:
    print("[SKIP] 생명보험가입정보: LIFE_INSU_OP 없음 — 공공데이터포털 활용신청 상세의 오퍼레이션 이름을 넣어 주세요")

DEFAULT_SD = {
    "SAFETYDATA_MISSING_URL": "https://www.safetydata.go.kr/V2/api/DSSP-IF-20597",
    "SAFETYDATA_SHELTER_URL": "https://www.safetydata.go.kr/V2/api/DSSP-IF-10804",
}

# 6~7. 안전데이터(safetydata) — 데이터마다 주소가 달라서 .env 에 요청주소를 넣어야 함
for name, key_name, url_name in [
    ("실종검색(안전데이터)", "SAFETYDATA_MISSING_KEY", "SAFETYDATA_MISSING_URL"),
    ("한파쉼터(안전데이터)", "SAFETYDATA_SHELTER_KEY", "SAFETYDATA_SHELTER_URL"),
]:
    k, u = env.get(key_name, ""), env.get(url_name, "") or DEFAULT_SD[url_name]
    if not k:
        print(f"[SKIP] {name}: {key_name} 없음")
        continue
    if not u:
        print(f"[SKIP] {name}: {url_name} 없음 — 안전데이터 상세화면의 '요청주소'(키 빼고)를 .env 에 넣어 주세요")
        continue
    try:
        r = requests.get(u.split("?")[0], params={"serviceKey": k, "returnType": "json", "pageNo": 1, "numOfRows": 10}, timeout=20)
        status, msg = summarize(name, r)
        if "실종" in name and status == "OK":
            msg = msg.split(" / 항목")[0] + " / 항목 이름만: " + msg.split("항목: ")[-1]
        print(f"[{status:4}] {name}: {msg}")
    except Exception as e:
        print(f"[FAIL] {name}: 호출 오류 {type(e).__name__}")
