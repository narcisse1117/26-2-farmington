"""
한국사회보장정보원 중앙부처복지서비스 API → backend/src/main/resources/static/data/welfare.json

- 목록: 생애주기 '노년'(lifeArray=006) 전부 + 에이전트가 쓰는 제도 이름(긴급복지·본인부담·치매·간병·퇴원·장기요양·돌봄)으로 검색한 것
- 상세: 서비스마다 지원 대상·선정 기준·서비스 내용·신청 방법·문의처·근거 법령·복지로 링크
- 공개 서비스 안내라 개인 정보가 없다. 키는 레포 루트 .env 의 DATA_GO_KR_KEY (값을 화면에 찍지 않음)

python build_welfare.py
"""
import html
import json
import re
import sys
import time
from datetime import date
from pathlib import Path
from urllib.parse import unquote

import requests

HERE = Path(__file__).resolve().parent
OUT = HERE.parent / "backend/src/main/resources/static/data/welfare.json"
BASE = "https://apis.data.go.kr/B554287/NationalWelfareInformationsV001/"

env = {}
for line in (HERE.parent / ".env").read_text(encoding="utf-8").splitlines():
    if "=" in line and not line.lstrip().startswith("#"):
        k, v = line.split("=", 1)
        env[k.strip()] = v.strip().strip('"')
KEY = env.get("DATA_GO_KR_KEY", "")
if not KEY:
    sys.exit("DATA_GO_KR_KEY 가 비어 있어요")
if "%" in KEY:
    KEY = unquote(KEY)

WORDS = ["긴급복지", "본인부담", "치매", "간병", "퇴원", "장기요양", "돌봄", "재난적의료비", "노인맞춤"]


def clean(s):
    s = html.unescape(s or "").replace("\r", "\n")
    s = re.sub(r"[ \t]+", " ", s)
    s = re.sub(r"\n\s*\n+", "\n", s)
    return s.strip()


def tag(xml, name):
    m = re.search(rf"<{name}>(.*?)</{name}>", xml, re.S)
    return clean(m.group(1)) if m else ""


def tags(xml, block, name):
    return [clean(x) for b in re.findall(rf"<{block}>(.*?)</{block}>", xml, re.S) for x in re.findall(rf"<{name}>(.*?)</{name}>", b, re.S)]


def get(op, params):
    for i in range(3):
        try:
            r = requests.get(BASE + op, params={"serviceKey": KEY, **params}, timeout=15)
            if r.status_code == 200 and ("SUCCESS" in r.text or "<resultCode>0</resultCode>" in r.text):
                return r.text
        except requests.RequestException:
            pass
        time.sleep(1 + i)
    return ""


def listing(extra):
    ids = {}
    page = 1
    while True:
        x = get("NationalWelfarelistV001", {"callTp": "L", "pageNo": page, "numOfRows": 100, "srchKeyCode": "001", **extra})
        rows = re.findall(r"<servList>(.*?)</servList>", x, re.S)
        for r in rows:
            ids[tag(r, "servId")] = {"name": tag(r, "servNm"), "digest": tag(r, "servDgst"), "link": tag(r, "servDtlLink"),
                                     "life": tag(r, "lifeArray"), "theme": tag(r, "intrsThemaArray"),
                                     "dept": " ".join(x for x in (tag(r, "jurMnofNm"), tag(r, "jurOrgNm")) if x),
                                     "provide": tag(r, "srvPvsnNm"), "contact": tag(r, "rprsCtadr")}
        total = int((re.findall(r"<totalCount>(\d+)", x) or ["0"])[0])
        if page * 100 >= total or not rows:
            return ids
        page += 1


found = listing({"lifeArray": "006"})
print("노년:", len(found), flush=True)
for w in WORDS:
    more = listing({"searchWrd": w})
    print(f"검색 '{w}':", len(more), flush=True)
    for k, v in more.items():
        found.setdefault(k, v)

# 상세 API는 하루 요청 수가 작다: 이미 받은 상세는 다시 부르지 않고, 못 받으면 목록 정보만 둔다 (다음에 다시 돌리면 채워짐)
before = {}
if OUT.exists():
    try:
        before = {x["servId"]: x for x in json.loads(OUT.read_text(encoding="utf-8")).get("items", []) if x.get("detailed")}
    except (ValueError, KeyError):
        before = {}
limited = False


def detail(sid, base):
    global limited
    entry = {"servId": sid, "name": base["name"], "dept": base["dept"], "digest": base["digest"], "provide": base["provide"],
             "target": "", "criteria": "", "content": "", "apply": [], "contacts": [base["contact"]] if base["contact"] else [],
             "laws": [], "life": base["life"], "link": base["link"], "detailed": False}
    if sid in before:
        return {**entry, **before[sid]}
    if limited:
        return entry
    try:
        r = requests.get(BASE + "NationalWelfaredetailedV001", params={"serviceKey": KEY, "callTp": "D", "servId": sid}, timeout=15)
    except requests.RequestException:
        return entry
    if r.status_code == 429 or "LIMITED_NUMBER" in r.text:
        limited = True
        print("상세 API 하루 한도 초과 → 나머지는 목록 정보만 (내일 다시 돌리면 채움)", flush=True)
        return entry
    d = r.text
    if "<servNm>" not in d:
        return entry
    entry.update({
        "name": tag(d, "servNm") or base["name"],
        "dept": tag(d, "jurMnofNm") or base["dept"],
        "target": tag(d, "tgtrDtlCn"),
        "criteria": tag(d, "slctCritCn"),
        "content": tag(d, "alwServCn"),
        "apply": [x for x in tags(d, "applmetList", "servSeDetailNm") if x],
        "contacts": [x for x in tags(d, "inqplCtadrList", "servSeDetailNm") if x][:3] or entry["contacts"],
        "laws": [x for x in tags(d, "baslawList", "servSeDetailNm") if x][:5],
        "detailed": True,
    })
    time.sleep(0.2)
    return entry


# 에이전트가 코드에서 쓰는 서비스(WLF…)를 먼저 받는다: 하루 한도(약 100건)에 걸려도 쓰는 것부터 채워지게.
# 목록 검색에 안 걸린 서비스도 코드에 있으면 상세로 바로 받는다
USED = sorted(set(re.findall(r"WLF\d{8}", " ".join(p.read_text(encoding="utf-8", errors="ignore")
              for p in (HERE.parent / "backend/src/main").rglob("*") if p.suffix in (".java", ".yml") and p.is_file()))))
for sid in USED:
    found.setdefault(sid, {"name": "", "digest": "", "link": "", "life": "", "theme": "", "dept": "", "provide": "", "contact": ""})
order = USED + [k for k in sorted(found) if k not in USED]
done = {sid: detail(sid, found[sid]) for sid in order}
items = [done[sid] for sid in sorted(done) if done[sid]["name"]]   # 상세도 못 받고 이름도 없는 것은 뺀다
print("에이전트가 쓰는 서비스 상세:", sum(1 for sid in USED if done[sid]["detailed"]), "/", len(USED), flush=True)
print("상세 있음:", sum(1 for x in items if x["detailed"]), "/", len(items), flush=True)

OUT.write_text(json.dumps({
    "title": "중앙부처 복지서비스 (노년 + 사고 대응 관련 제도)",
    "source": f"한국사회보장정보원 중앙부처복지서비스 API ({date.today().isoformat()} 받음)",
    "items": items,
}, ensure_ascii=False, indent=1), encoding="utf-8")
print("저장:", OUT.name, len(items), "건")
