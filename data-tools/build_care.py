"""
에이전트가 쓰는 돌봄·치료 자원 데이터를 서울만 골라 static/data 에 저장한다.

  python data-tools/build_care.py

- care.json      통합돌봄 서비스 자원 (기관 단위로 묶음, 프로그램 목록 포함). 좌표 없이 구 단위로 찾는다
- homecare.json  재택의료센터 (좌표)
- mental.json    정신건강복지센터·보건소·자살예방·중독관리 등 (좌표). 개인 의원·재활시설은 뺀다
- dementia_stats.json  구별 65세 이상 추정 치매·경도인지장애 (최신 연도)
- ltc.json       기존 장기요양기관 레이어에 평가 등급(grade)을 붙인다 (이름+구가 같은 기관, 가장 최근 평가)

원본은 레포 밖 '다운로드 파일' 폴더 (RAW_DIR 로 바꿀 수 있음). 주소→좌표는 build_layers 와 같은 캐시를 쓴다.
"""
import json
import re
from collections import defaultdict

import build_layers as bl
from build_layers import RAW, OUT, GU, read_csv_any, gu_of, save, geocode_all, with_coords

SEOUL = "서울특별시"


def care():
    d = read_csv_any(RAW / "국민건강보험공단_통합돌봄 서비스 자원_20260630.csv").fillna("")
    d = d[(d["시도"] == SEOUL) & ~((d["대분류"] == "보건의료") & (d["중분류"] == "기타"))]
    orgs = {}
    for _, r in d.iterrows():
        k = (r["서비스 제공기관명"], r["기관주소"])
        o = orgs.setdefault(k, {"name": r["서비스 제공기관명"], "tel": str(r["기관연락처"]), "addr": bl.clean_addr(r["기관주소"]),
                                "gu": r["시군구"] if r["시군구"] in GU else gu_of(r["기관주소"]), "services": []})
        s = {"cat": r["대분류"], "sub": r["중분류"], "program": r["프로그램명칭"]}
        if s not in o["services"]:
            o["services"].append(s)
    items = [o for o in orgs.values() if o["gu"]]
    count = defaultdict(int)
    for o in items:
        for s in o["services"]:
            count[f'{s["cat"]}/{s["sub"]}'] += 1
    save("care", {"title": "통합돌봄 서비스 자원", "source": "국민건강보험공단 통합돌봄 서비스 자원 (2026-06-30)",
                  "kinds": dict(sorted(count.items(), key=lambda x: -x[1])), "items": items})


def homecare_src():
    d = read_csv_any(RAW / "국민건강보험공단_재택의료센터 주소정보.csv").fillna("")
    d = d[d["주소"].str.startswith(SEOUL)]
    return [{"name": r["재택의료센터 기관명"], "kind": r["재택의료센터기관종별"], "addr": bl.clean_addr(r["주소"])} for _, r in d.iterrows()]


MENTAL_KEEP = {"기초정신건강복지센터", "광역정신건강복지센터", "자살예방센터", "중독관리통합지원센터", "보건소",
               "종합병원", "상급종합병원", "병원", "공립", "국립"}


def mental_src():
    d = read_csv_any(RAW / "보건복지부 국립정신건강센터_정신건강 관련기관 정보_20220301.csv").fillna("")
    d = d[d["주소"].str.startswith(SEOUL) & d["기관구분"].isin(MENTAL_KEEP)]
    return [{"name": r["기관명"], "kind": r["기관구분"], "addr": bl.clean_addr(r["주소"]), "web": r["홈페이지"]} for _, r in d.iterrows()]


def num(x):
    return float(str(x).replace("%", "").replace(",", "").strip())


def dementia_stats():
    d = read_csv_any(RAW / "보건복지부_시군구별 치매현황_20251231.csv")
    d = d[(d["시도"] == SEOUL) & (d["성별"] == "전체") & d["연령별"].str.replace(" ", "").eq("65세이상") & d["시군구"].isin(GU)]
    year = int(d["연도"].max())
    d = d[d["연도"] == year]
    items = [{"gu": r["시군구"], "pop65": round(num(r["노인인구수"])), "dementia": round(num(r["추정치매환자수"])),
              "rate": num(r["추정치매환자유병률"]), "mci": round(num(r["추정경도인지장애 진단자수"])),
              "mciRate": num(r["추정경도인지장애진단자 유병률"])} for _, r in d.iterrows()]
    save("dementia_stats", {"title": "구별 추정 치매 현황 (65세 이상)", "year": year,
                            "source": f"보건복지부 시군구별 치매현황 ({year})", "items": items})


def norm(s):
    return re.sub(r"[\s()·.,\-]", "", str(s))


def ltc_grades():
    d = read_csv_any(RAW / "국민건강보험공단_장기요양기관 평가 결과_20260625.csv").fillna("")
    d = d[d["관할시도명"] == SEOUL].sort_values("평가일자")
    grade = {}
    for _, r in d.iterrows():  # 날짜 순이라 마지막 평가가 남는다
        if r["평가등급"]:
            grade[(r["관할시군구명"], norm(r["장기요양기관명"]))] = (r["평가등급"], str(r["평가일자"])[:4])
    p = OUT / "ltc.json"
    ltc = json.loads(p.read_text(encoding="utf-8"))
    hit = 0
    for it in ltc["items"]:
        g = grade.get((it.get("gu"), norm(it["name"])))
        if g:
            it["grade"], it["gradeYear"] = g
            hit += 1
    ltc["gradeSource"] = "국민건강보험공단 장기요양기관 평가 결과 (2026-06-25)"
    save("ltc", ltc)
    print(f"[..  ] 평가 등급 붙은 기관: {hit}/{len(ltc['items'])}")


def main():
    hc, mt = homecare_src(), mental_src()
    left = geocode_all([(i["addr"], i["name"]) for i in hc + mt])
    if left:
        print(f"[확인] 좌표 못 찾은 주소 {left}건 — 한 번 더 돌리면 이어서 찾음")
    care()
    for name, title, src, items in (
        ("homecare", "재택의료센터", "국민건강보험공단 재택의료센터 주소정보", hc),
        ("mental", "정신건강 관련기관", "국립정신건강센터 정신건강 관련기관 정보 (2022-03-01)", mt),
    ):
        ok, miss = with_coords(items)
        save(name, {"title": title, "source": src, "items": ok, "missing": miss})
    dementia_stats()
    ltc_grades()


if __name__ == "__main__":
    main()
