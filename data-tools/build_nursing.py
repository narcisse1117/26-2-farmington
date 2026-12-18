"""
간호·간병통합서비스 운영 병원 (서울) → static/data/nursing.json   (계획서 표 8 ③ 행정)

- 원본: 국민건강보험공단_간호간병통합서비스 운영기관 현황 (공공데이터포털 15104803, 2026-10-23 갱신)
  '다운로드 파일/간호간병통합서비스_운영기관.csv' (연번,종별,기관명,병동구분,지역,주소,병동수,병상수)
- 같은 병원이 병동구분(일반·재활 등)으로 여러 줄이면 하나로 합치고 병동·병상 수를 더한다
- 좌표는 카카오 주소 검색 (build_layers.geocode_all, KAKAO_REST_KEY 는 ../.env, 값은 출력하지 않음)

실행: python build_nursing.py
"""
from collections import OrderedDict

from build_layers import RAW, read_csv_any, gu_of, save, geocode_all, clean_addr, cache

SRC = "국민건강보험공단 간호간병통합서비스 운영기관 현황 (공공데이터포털, 2026-10-23 갱신) · 위치 카카오 지도"


def main():
    d = read_csv_any(RAW / "간호간병통합서비스_운영기관.csv").fillna("")
    d = d[d["지역"].astype(str).str.startswith("서울")]
    rows = OrderedDict()
    for _, r in d.iterrows():
        name = str(r["기관명"]).strip()
        x = rows.setdefault(name, dict(name=name, kind=str(r["종별"]).strip(), wards=0, beds=0, types=[], addr=clean_addr(r["주소"])))
        x["wards"] += int(float(r["병동수"] or 0))
        x["beds"] += int(float(r["병상수"] or 0))
        t = str(r["병동구분"]).strip()
        if t and t not in x["types"]:
            x["types"].append(t)
    pairs = [(x["addr"], x["name"]) for x in rows.values()]
    left = geocode_all(pairs)
    items = []
    for x in rows.values():
        ll = cache.get(x["addr"]) or []
        if len(ll) != 2:
            print(f"[확인] 좌표 못 찾음: {x['name']}")
            continue
        items.append(dict(name=x["name"], kind=x["kind"], addr=x["addr"], gu=gu_of(x["addr"]), wards=x["wards"], beds=x["beds"],
                          types=x["types"], lat=ll[0], lng=ll[1]))
    save("nursing", dict(title="간호·간병통합서비스 운영 병원 (서울)", source=SRC, items=items))
    if left:
        print(f"[..  ] 좌표가 남았어요 ({left}건) · 한 번 더 실행하세요")


if __name__ == "__main__":
    main()
