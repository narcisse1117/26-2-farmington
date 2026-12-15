"""서울 건물 레이어 (구별 파일) 만들기

원본: 다운로드 파일/AL_D010_11_*/ (국가공간정보포털 GIS건물통합정보, 서울, EPSG:5186)
결과: backend/src/main/resources/static/data/buildings/{시군구코드}.json.gz  (25개)

용량을 줄이려고 GeoJSON 대신 이렇게 담는다 (브라우저가 gzip을 풀어서 읽음)
    {"gu": "종로구", "code": "11110", "b": [[층수, 사용승인연도, x0, y0, dx1, dy1, ...], ...]}
    x, y = 경도·위도 × 100000 (정수, 약 1m), 두 번째 점부터는 앞 점과의 차이

실행 (몇 분 걸림)
    pip install pyshp pyproj
    cd C:\\Dev\\Farming\\meonjeobom\\data-tools
    python build_buildings.py
"""
import glob
import gzip
import json
import os
import sys
import time
from pathlib import Path

try:
    sys.stdout.reconfigure(encoding="utf-8")
except Exception:
    pass

import shapefile  # pyshp
from pyproj import Transformer

HERE = Path(__file__).resolve().parent
RAW = Path(os.environ.get("RAW_DIR") or HERE.parent.parent / "다운로드 파일")
OUT = HERE.parent / "backend" / "src" / "main" / "resources" / "static" / "data" / "buildings"
OUT.mkdir(parents=True, exist_ok=True)

GU = {"11110": "종로구", "11140": "중구", "11170": "용산구", "11200": "성동구", "11215": "광진구",
      "11230": "동대문구", "11260": "중랑구", "11290": "성북구", "11305": "강북구", "11320": "도봉구",
      "11350": "노원구", "11380": "은평구", "11410": "서대문구", "11440": "마포구", "11470": "양천구",
      "11500": "강서구", "11530": "구로구", "11545": "금천구", "11560": "영등포구", "11590": "동작구",
      "11620": "관악구", "11650": "서초구", "11680": "강남구", "11710": "송파구", "11740": "강동구"}

MIN_AREA = 20.0   # ㎡ 보다 작은 건물(창고·가설 등)은 뺌
TOL = 0.8         # 단순화 허용 오차 (m)


def area(pts):
    s = 0.0
    for (x1, y1), (x2, y2) in zip(pts, pts[1:] + pts[:1]):
        s += x1 * y2 - x2 * y1
    return abs(s) / 2


def simplify(pts, tol=TOL):
    """Douglas-Peucker (미터 좌표)"""
    if len(pts) <= 4:
        return pts
    keep = [False] * len(pts)
    keep[0] = keep[-1] = True
    stack = [(0, len(pts) - 1)]
    while stack:
        a, b = stack.pop()
        (x1, y1), (x2, y2) = pts[a], pts[b]
        dx, dy = x2 - x1, y2 - y1
        L = (dx * dx + dy * dy) ** 0.5 or 1e-9
        best, idx = -1.0, -1
        for i in range(a + 1, b):
            x0, y0 = pts[i]
            d = abs(dy * x0 - dx * y0 + x2 * y1 - y2 * x1) / L
            if d > best:
                best, idx = d, i
        if best > tol:
            keep[idx] = True
            stack += [(a, idx), (idx, b)]
    out = [p for p, k in zip(pts, keep) if k]
    return out if len(out) >= 4 else pts


def main():
    shp = glob.glob(str(RAW / "AL_D010_11_*" / "*.shp"))
    if not shp:
        raise SystemExit(f"[확인 필요] {RAW} 에 AL_D010_11_* 폴더가 없음")
    r = shapefile.Reader(shp[0][:-4], encoding="cp949")
    names = [f[0] for f in r.fields[1:]]
    i_dong, i_date, i_fl = names.index("A3"), names.index("A13"), names.index("A26")
    tf = Transformer.from_crs("EPSG:5186", "EPSG:4326", always_xy=True)

    per = {c: [] for c in GU}
    start, n, kept = time.time(), r.numRecords, 0
    for k, sr in enumerate(r.iterShapeRecords()):
        rec = sr.record
        code = str(rec[i_dong])[:5]
        if code not in per:
            continue
        s = sr.shape
        if not s.points:
            continue
        end = s.parts[1] if len(s.parts) > 1 else len(s.points)
        ring = s.points[:end]
        if ring and ring[0] == ring[-1]:
            ring = ring[:-1]
        if len(ring) < 3 or area(ring) < MIN_AREA:
            continue
        ring = simplify(ring)
        try:
            fl = int(rec[i_fl] or 0)
        except (TypeError, ValueError):
            fl = 0
        y = str(rec[i_date] or "")[:4]
        yr = int(y) if y.isdigit() and 1900 < int(y) <= 2026 else 0
        per[code].append((fl, yr, ring))
        kept += 1
        if k % 100000 == 0:
            print(f"  {k:,}/{n:,} 읽음 ({time.time() - start:.0f}초)", flush=True)

    total = 0
    for code, rows in per.items():
        xs = [p[0] for _, _, ring in rows for p in ring]
        ys = [p[1] for _, _, ring in rows for p in ring]
        lng, lat = tf.transform(xs, ys)
        out, j = [], 0
        for fl, yr, ring in rows:
            row = [fl, yr]
            px = py = None
            for _ in ring:
                x, y = round(lng[j] * 100000), round(lat[j] * 100000)
                j += 1
                if px is None:
                    row += [x, y]
                else:
                    row += [x - px, y - py]
                px, py = x, y
            out.append(row)
        data = json.dumps({"gu": GU[code], "code": code, "b": out}, separators=(",", ":")).encode()
        p = OUT / f"{code}.json.gz"
        p.write_bytes(gzip.compress(data, 9))
        total += p.stat().st_size
        print(f"[OK  ] {GU[code]} {len(rows):,}동 → {p.stat().st_size / 1e6:.1f}MB")
    print(f"[OK  ] 서울 건물 {kept:,}동 (전체 {n:,}동 중 {MIN_AREA:.0f}㎡ 이상), 합계 {total / 1e6:.1f}MB, {time.time() - start:.0f}초")


if __name__ == "__main__":
    main()
