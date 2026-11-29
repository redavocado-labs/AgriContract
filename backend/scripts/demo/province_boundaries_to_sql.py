#!/usr/bin/env python3
"""
Converts the Free-GIS-Data 34-province boundaries (design §2.2.3) into the SQL that
load-province-boundaries.sh runs against product_db's province_boundary table (V13, #141).

Source (cite it, as the dataset asks):
    Nguyễn Duy Liêm. (2025). Dữ liệu GIS Việt Nam (Vietnam GIS Data).
    https://github.com/nguyenduy1133/Free-GIS-Data
    File: "Vietnam Administrative Divisions (Post-2025) - Đơn vị hành chính Việt Nam (Từ 2025)/Provinces.geojson"
    (34 provinces after Resolution 202/2025/QH15, synced from GSO; CRS84, i.e. longitude, latitude).

Usage (Python 3.9+, standard library only):
    python3 province_boundaries_to_sql.py Provinces.geojson > province-boundaries-free-gis-data-34-2025-07.sql

What it does:
- Maps each feature to the Province enum by its "Ma" code, not by its name: in the source, the feature with code 31
  (Đồng Tháp, merged with Tiền Giang) carries a copy of Lạng Sơn's attributes. The script checks that every other name
  matches, that feature 31 really lies in the Mekong delta, and that all 34 provinces appear exactly once.
- Simplifies the geometry (Douglas-Peucker, TOLERANCE_DEG) for a small file: the check only needs province-level
  accuracy. Borders are simplified once per shared stretch, so two neighbouring provinces keep exactly the same border
  and no gap or overlap opens between them. Rings that collapse (small islets) are dropped.
"""
import json
import sys
import unicodedata
from collections import defaultdict

DATASET_VERSION = "free-gis-data-34-2025-07"
# about 220 m at Vietnam's latitudes; a plot is compared with the provinces it touches, so a border plot matches both
TOLERANCE_DEG = 0.002
SOURCE_DECIMALS = 6
OUTPUT_DECIMALS = 5

# "Ma" code of the source -> (Province enum, the name the source gives it)
PROVINCES = {
    "01": ("HA_NOI", "Hà Nội"), "02": ("BAC_NINH", "Bắc Ninh"), "03": ("QUANG_NINH", "Quảng Ninh"),
    "04": ("HAI_PHONG", "Hải Phòng"), "05": ("HUNG_YEN", "Hưng Yên"), "06": ("NINH_BINH", "Ninh Bình"),
    "07": ("CAO_BANG", "Cao Bằng"), "08": ("TUYEN_QUANG", "Tuyên Quang"), "09": ("LAO_CAI", "Lào Cai"),
    "10": ("THAI_NGUYEN", "Thái Nguyên"), "11": ("LANG_SON", "Lạng Sơn"), "12": ("PHU_THO", "Phú Thọ"),
    "13": ("DIEN_BIEN", "Điện Biên"), "14": ("LAI_CHAU", "Lai Châu"), "15": ("SON_LA", "Sơn La"),
    "16": ("THANH_HOA", "Thanh Hóa"), "17": ("NGHE_AN", "Nghệ An"), "18": ("HA_TINH", "Hà Tĩnh"),
    "19": ("QUANG_TRI", "Quảng Trị"), "20": ("HUE", "Huế"), "21": ("DA_NANG", "Đà Nẵng"),
    "22": ("QUANG_NGAI", "Quảng Ngãi"), "23": ("KHANH_HOA", "Khánh Hòa"), "24": ("GIA_LAI", "Gia Lai"),
    "25": ("DAK_LAK", "Đắk Lắk"), "26": ("LAM_DONG", "Lâm Đồng"), "27": ("TAY_NINH", "Tây Ninh"),
    "28": ("DONG_NAI", "Đồng Nai"), "30": ("VINH_LONG", "Vĩnh Long"),
    # mislabelled in the source as "Lạng Sơn" (see above); checked by its position below
    "31": ("DONG_THAP", None),
    "32": ("AN_GIANG", "An Giang"), "33": ("CAN_THO", "Cần Thơ"), "34": ("CA_MAU", "Cà Mau"),
    "79": ("HO_CHI_MINH", "TP. Hồ Chí Minh"),
}


def nfc(text):
    return unicodedata.normalize("NFC", text)


def perpendicular_distance(p, a, b):
    (x, y), (x1, y1), (x2, y2) = p, a, b
    dx, dy = x2 - x1, y2 - y1
    if dx == 0 and dy == 0:
        return ((x - x1) ** 2 + (y - y1) ** 2) ** 0.5
    t = max(0.0, min(1.0, ((x - x1) * dx + (y - y1) * dy) / (dx * dx + dy * dy)))
    return ((x - (x1 + t * dx)) ** 2 + (y - (y1 + t * dy)) ** 2) ** 0.5


def douglas_peucker(points, tolerance):
    """Keeps both ends; iterative, so long borders do not hit the recursion limit."""
    if len(points) < 3:
        return list(points)
    keep = [False] * len(points)
    keep[0] = keep[-1] = True
    stack = [(0, len(points) - 1)]
    while stack:
        first, last = stack.pop()
        index, distance = None, tolerance
        for i in range(first + 1, last):
            d = perpendicular_distance(points[i], points[first], points[last])
            if d > distance:
                index, distance = i, d
        if index is not None:
            keep[index] = True
            stack.append((first, index))
            stack.append((index, last))
    return [p for p, k in zip(points, keep) if k]


def simplify_ring(ring, owners, cache):
    """ring: closed list of points. Splits it where the set of provinces sharing a vertex changes, so each shared
    border stretch is simplified once, the same way for both sides."""
    pts = ring[:-1] if ring[0] == ring[-1] else ring
    n = len(pts)
    nodes = [i for i in range(n)
             if owners[pts[i]] != owners[pts[i - 1]] or owners[pts[i]] != owners[pts[(i + 1) % n]]]
    if not nodes:
        # wholly inside one owner set (an island or an inner ring): anchor at the first and the farthest point
        far = max(range(n), key=lambda i: (pts[i][0] - pts[0][0]) ** 2 + (pts[i][1] - pts[0][1]) ** 2)
        nodes = [0, far] if far else [0]
    out = []
    for k, start in enumerate(nodes):
        end = nodes[(k + 1) % len(nodes)]
        chain = pts[start:end + 1] if end > start else pts[start:] + pts[:end + 1]
        forward, backward = tuple(chain), tuple(reversed(chain))
        key = min(forward, backward)
        if key not in cache:
            cache[key] = douglas_peucker(list(key), TOLERANCE_DEG)
        simplified = cache[key] if key == forward else list(reversed(cache[key]))
        out.extend(simplified[:-1])
    out.append(out[0])
    return out if len(set(out[:-1])) >= 3 else None


def wkt_ring(ring):
    return "(" + ", ".join(f"{x:.{OUTPUT_DECIMALS}f} {y:.{OUTPUT_DECIMALS}f}" for x, y in ring) + ")"


def main(path):
    with open(path, encoding="utf-8") as source:
        features = json.load(source)["features"]

    seen = {}
    for feature in features:
        props = feature["properties"]
        code = props["Ma"]
        if code not in PROVINCES:
            sys.exit(f"unknown province code {code} ({props.get('TinhThanh')})")
        enum, name = PROVINCES[code]
        if name is not None and nfc(props["TinhThanh"]) != nfc(name):
            sys.exit(f"code {code}: expected {name}, the source says {props['TinhThanh']}")
        if code in seen:
            sys.exit(f"code {code} appears twice")
        seen[code] = [[[(round(x, SOURCE_DECIMALS), round(y, SOURCE_DECIMALS)) for x, y, *_ in ring]
                       for ring in polygon] for polygon in feature["geometry"]["coordinates"]]
    if set(seen) != set(PROVINCES):
        sys.exit(f"missing provinces: {sorted(set(PROVINCES) - set(seen))}")
    # the mislabelled feature 31 must be the Mekong delta province, not Lạng Sơn on the Chinese border
    lats = [y for polygon in seen["31"] for ring in polygon for _, y in ring]
    if not (9.5 < min(lats) and max(lats) < 11.5):
        sys.exit("feature 31 is not where Đồng Tháp is; check the source before loading it")

    owners = defaultdict(set)
    for code, polygons in seen.items():
        for polygon in polygons:
            for ring in polygon:
                for point in ring:
                    owners[point].add(code)

    cache = {}
    print("-- Province boundaries for the origin province cross-check (design §2.2.2/§2.2.3, #141, D107).")
    print("-- Source: Nguyễn Duy Liêm. (2025). Dữ liệu GIS Việt Nam (Vietnam GIS Data).")
    print("--         https://github.com/nguyenduy1133/Free-GIS-Data, Provinces.geojson (post-2025, 34 provinces).")
    print(f"-- Generated by province_boundaries_to_sql.py: Douglas-Peucker {TOLERANCE_DEG} deg with shared borders kept")
    print("-- identical, coordinates longitude latitude (WGS84). Not a Flyway migration: loaded by")
    print("-- load-province-boundaries.sh; re-running it replaces only this dataset version's rows.")
    print(f"DELETE FROM province_boundary WHERE dataset_version = '{DATASET_VERSION}';")
    for code in sorted(seen, key=lambda c: PROVINCES[c][0]):
        polygons = []
        for polygon in seen[code]:
            rings = [simplify_ring(ring, owners, cache) for ring in polygon]
            if rings[0] is None:
                continue  # an islet smaller than the tolerance
            polygons.append("(" + ", ".join(wkt_ring(r) for r in rings if r is not None) + ")")
        enum = PROVINCES[code][0]
        print(f"INSERT INTO province_boundary (dataset_version, province, geom) VALUES ('{DATASET_VERSION}', "
              f"'{enum}', ST_GeomFromText('MULTIPOLYGON({', '.join(polygons)})', 4326, 'axis-order=long-lat'));")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit("usage: province_boundaries_to_sql.py Provinces.geojson")
    main(sys.argv[1])
