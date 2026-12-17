"""
심리고립 치료·회복(계획서 표 8 ⑤ "지역 노인복지관의 사회적 관계망 형성 프로그램 맞춤 매칭")에 쓰는 곳을 static/data/social.json 하나로 모은다.

  python data-tools/build_social.py      (좌표 찾기가 덜 끝나면 다시 돌리면 이어서 찾는다)

- halls   노인복지관·종합사회복지관: '서울시 ○○구 사회복지시설 목록' CSV(서울 열린데이터광장, 구마다 따로)의 노인복지관
          + 통합돌봄 서비스 자원(care.json 원본 CSV)의 복지관. 프로그램은 통합돌봄 자원에 있을 때만 (없으면 빈 목록 → 앱은 '전화로 물어보기')
- halls 의 프로그램 유형(동네모임·노래체조·스마트폰·나들이·마음건강·식사)은 이름에서 코드가 나눈다
- centers 경로당: '서울시 경로당 정보' CSV. 전화번호는 경로당이 아니라 구청 담당 부서라 deptTel 로 둔다
원본은 레포 밖 '다운로드 파일' 폴더. 좌표는 카카오 주소 검색(KAKAO_REST_KEY, 어드민 키 아님) · 캐시 data-tools/.cache
"""
import glob
import json
import re

from build_layers import RAW, OUT, read_csv_any, save, geocode_all, cache, clean_addr, gu_of, KAKAO, CACHE
import requests

KINDS = [
    ("동네모임", r"모임|친구|이웃|관계|교류|자조|공동체|동아리|사랑방"),
    ("노래·체조", r"노래|합창|체조|운동|건강100세|댄스|요가|걷기"),
    ("스마트폰·배움", r"스마트폰|정보화|디지털|컴퓨터|교실|교육|한글|강좌"),
    ("나들이·문화", r"나들이|문화|여가|체험|영화|공연|여행"),
    ("마음건강", r"마음|우울|정서|상담|심리"),
    ("함께 식사", r"식사|급식|도시락|반찬|경로식당"),
]


def kinds(programs):
    out = []
    for k, pat in KINDS:
        if any(re.search(pat, p) for p in programs):
            out.append(k)
    return out


def care_programs():
    """통합돌봄 자원 원본에서 복지관 이름 → 프로그램 목록"""
    d = json.loads((OUT / "care.json").read_text(encoding="utf-8"))
    progs = {}
    for it in d["items"]:
        if "복지관" in it["name"]:
            progs[(it["gu"], it["name"].replace(" ", ""))] = {"name": it["name"], "addr": it.get("addr"), "tel": it.get("tel"),
                                                              "gu": it["gu"], "programs": [s["program"].strip() for s in it["services"]]}
    return progs


def halls():
    found = {}
    files = sorted(glob.glob(str(RAW / "서울시 *구 사회복지시설 목록.csv")))
    for f in files:
        d = read_csv_any(f)
        for _, r in d.iterrows():
            kind = str(r.get("시설종류명(시설유형)", ""))
            name = str(r["시설명"]).strip()
            if "노인복지관" not in kind and not re.search(r"(노인|경로)복지관$|종합복지관$|사회복지관$", name):
                continue
            gu = str(r.get("시군구명") or gu_of(str(r["시설주소"])))
            tel = str(r.get("전화번호") or "").strip()
            found[(gu, name.replace(" ", ""))] = {"name": name, "gu": gu, "addr": clean_addr(r["시설주소"]),
                                                  "tel": "" if tel in ("nan", "None") else tel, "programs": []}
    for k, v in care_programs().items():
        if k in found:
            found[k]["programs"] = v["programs"]
            found[k]["tel"] = found[k]["tel"] or v["tel"] or ""
        else:
            found[k] = {**v, "addr": clean_addr(v["addr"] or "")}
    items = list(found.values())
    print(f"[..  ] 복지관 {len(items)}곳 (구 목록 CSV {len(files)}개 + 통합돌봄 자원)")
    return items


def centers():
    path = RAW / "서울시 경로당 정보.csv"
    if not path.exists():
        print("[건너뜀] 서울시 경로당 정보.csv 없음")
        return []
    d = read_csv_any(path)
    out = []
    for _, r in d.iterrows():
        out.append({"name": str(r["시설명(경로당명)"]).replace(" ", "") + ("" if str(r["시설명(경로당명)"]).endswith("경로당") else " 경로당"),
                    "gu": str(r["시군구명"]), "addr": clean_addr(r["주소(도로명)"]), "dept": str(r["담당부서"]), "deptTel": str(r["전화번호"])})
    return out


TEL_CACHE = CACHE.parent / "place_tel.json"


def fill_tels(items):
    """전화가 빈 복지관은 카카오 장소 검색(키워드: 구 + 이름)에서 대표 전화를 찾는다. 이름이 같은 곳만 쓴다"""
    tels = json.loads(TEL_CACHE.read_text(encoding="utf-8")) if TEL_CACHE.exists() else {}
    for it in items:
        if it.get("tel"):
            continue
        q = f"{it['gu']} {it['name']}"
        if not tels.get(q):
            try:
                r = requests.get("https://dapi.kakao.com/v2/local/search/keyword.json", params={"query": q},
                                 headers={"Authorization": f"KakaoAK {KAKAO}"}, timeout=10)
                road = it["addr"].replace("서울특별시", "서울").replace(" ", "")
                # 이름이 같거나 도로명 주소가 같은 곳 (예: 약수노인복지관 = 카카오 '약수노인종합복지관', 다산로6길 11)
                docs = [d for d in r.json().get("documents", []) if d.get("phone")
                        and (d.get("place_name", "").replace(" ", "") == it["name"].replace(" ", "") or d.get("road_address_name", "").replace(" ", "") == road)]
                tels[q] = docs[0].get("phone", "") if docs else ""
            except Exception:
                continue
        it["tel"] = tels[q]
    TEL_CACHE.write_text(json.dumps(tels, ensure_ascii=False), encoding="utf-8")


def coords(items):
    ok, miss = [], 0
    for it in items:
        c = cache.get(it["addr"])
        if c and 37.41 < c[0] < 37.72 and 126.76 < c[1] < 127.19:   # 서울 밖으로 잘못 찾은 좌표는 버린다
            ok.append({**it, "lat": c[0], "lng": c[1]})
        else:
            miss += 1
    return ok, miss


def main():
    h, c = halls(), centers()
    fill_tels(h)
    left = geocode_all([(i["addr"], i["name"]) for i in h + c], budget_sec=240)
    h2, hm = coords(h)
    c2, cm = coords(c)
    for i in h2:
        i["kinds"] = kinds(i["programs"])
    save("social", {
        "title": "노인복지관 · 경로당",
        "source": "서울 열린데이터광장 서울시 경로당 정보 · 구별 사회복지시설 목록 · 국민건강보험공단 통합돌봄 서비스 자원 (복지관 전화 일부는 카카오 장소 검색)",
        "kinds": [k for k, _ in KINDS],
        "items": h2, "centers": c2, "missing": {"halls": hm, "centers": cm}})
    if left:
        print(f"[다시] 좌표를 못 찾은 주소 {left}건이 남았어요 · 다시 돌리면 이어서 찾아요")


if __name__ == "__main__":
    main()
