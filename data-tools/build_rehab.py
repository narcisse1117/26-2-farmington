"""
퇴원 뒤 재활 기관 (서울) → static/data/rehab.json

- 회복기 재활의료기관: 보건복지부 제3기 재활의료기관 지정 명단 (2026.3~2029.2) 서울 11곳.
  명단은 이름만 있어 카카오 장소 검색으로 주소·전화·좌표를 붙인다 (병원 분류만, 이름이 맞는 것만)
- 재활환자 재택의료 · 가정간호 · 지역사회중심재활(보건소): 국민건강보험공단 통합돌봄 서비스 자원 (2026-06-30)
- 방문간호: 국민건강보험공단 장기요양기관 시설별 현황 (ltc.json 의 방문간호, 이미 좌표 있음)

실행: python build_rehab.py   (KAKAO_REST_KEY 는 ../.env, 값은 출력하지 않음)
"""
import json
import re

import requests

import build_layers as bl
from build_layers import RAW, OUT, GU, read_csv_any, gu_of, save, geocode_all

# 제3기 재활의료기관 (서울 11곳) — 보건복지부 2026-02-20 발표
DESIGNATED = ["국립재활원", "로이병원", "서울재활병원", "서울큰나무병원", "서울퍼스트병원", "송파드림재활병원",
              "에이치플러스자립병원", "명지춘혜재활병원", "제니스병원", "청담병원", "포근한병원"]
# 지정 명단의 이름과 지도에 등록된 이름이 다른 곳
SEARCH_AS = {"에이치플러스자립병원": "에이치플러스 재활자립병원", "포근한병원": "포근한재활병원"}
SRC_DESIGNATED = "보건복지부 제3기 재활의료기관 지정 (2026.3~2029.2) · 위치 카카오 지도"
SRC_CARE = "국민건강보험공단 통합돌봄 서비스 자원 (2026-06-30)"
SRC_LTC = "국민건강보험공단 장기요양기관 시설별 현황 (2026-06-10)"

PROGRAMS = {  # 통합돌봄 프로그램 → 우리 분류
    "재활환자 재택의료 시범사업": "재활 재택의료",
    "가정간호": "가정간호",
    "지역사회중심재활사업": "지역사회중심재활",
    "지역사회중심 재활사업": "지역사회중심재활",
    "지역사회 중심재활사업": "지역사회중심재활",
}


def norm(s):
    return re.sub(r"\s|의료법인|\(.*?\)", "", s)


def designated():
    h = {"Authorization": f"KakaoAK {bl.KAKAO}"}
    out = []
    for name in DESIGNATED:
        q = SEARCH_AS.get(name, name)
        r = requests.get("https://dapi.kakao.com/v2/local/search/keyword.json", params={"query": q}, headers=h, timeout=10)
        docs = [d for d in r.json().get("documents", []) if norm(q) in norm(d["place_name"]) and d["address_name"].startswith("서울")]
        if not docs:
            print(f"[확인] 못 찾음: {name}")
            continue
        d = docs[0]
        addr = d.get("road_address_name") or d["address_name"]
        out.append(dict(name=name, kind="회복기 재활의료기관", addr=addr, tel=d.get("phone") or "",
                        lat=bl.r5(d["y"]), lng=bl.r5(d["x"]), gu=gu_of(addr), source=SRC_DESIGNATED))
    return out


def from_care():
    d = read_csv_any(RAW / "국민건강보험공단_통합돌봄 서비스 자원_20260630.csv").fillna("")
    d = d[(d["시도"] == "서울특별시") & d["프로그램명칭"].str.strip().isin(PROGRAMS.keys())]
    orgs = {}
    for _, r in d.iterrows():
        k = (r["서비스 제공기관명"], r["기관주소"])
        o = orgs.setdefault(k, dict(name=r["서비스 제공기관명"], kinds=set(), addr=bl.clean_addr(r["기관주소"]),
                                    tel=str(r["기관연락처"]), gu=r["시군구"] if r["시군구"] in GU else gu_of(r["기관주소"])))
        o["kinds"].add(PROGRAMS[r["프로그램명칭"].strip()])
    items = list(orgs.values())
    geocode_all([(o["addr"], o["name"]) for o in items])
    out = []
    for o in items:
        ll = bl.cache.get(o["addr"]) or []
        if len(ll) != 2 or not o["gu"]:
            continue
        out.append(dict(name=o["name"], kind=" · ".join(sorted(o["kinds"])), addr=o["addr"], tel=o["tel"],
                        lat=ll[0], lng=ll[1], gu=o["gu"], source=SRC_CARE))
    return out


def from_ltc():
    ltc = json.loads((OUT / "ltc.json").read_text(encoding="utf-8"))
    return [dict(name=x["name"], kind="방문간호", addr=x["addr"], tel="", lat=x["lat"], lng=x["lng"], gu=x.get("gu", ""), source=SRC_LTC)
            for x in ltc["items"] if x.get("kind") == "방문간호"]


def main():
    a, b, c = designated(), from_care(), from_ltc()
    # 지정 재활병원이 통합돌봄 재활 사업도 하면 한 줄로 합친다
    by = {x["name"]: x for x in a}
    b = [x for x in b if not (x["name"] in by and by[x["name"]].update(kind=by[x["name"]]["kind"] + " · " + x["kind"]) is None)]
    print(f"[ok] 재활의료기관 {len(a)} · 통합돌봄 재활 {len(b)} · 방문간호 {len(c)}")
    save("rehab", {"title": "재활 기관", "source": f"{SRC_DESIGNATED}; {SRC_CARE}; {SRC_LTC}",
                   "items": a + b + c})


if __name__ == "__main__":
    main()
