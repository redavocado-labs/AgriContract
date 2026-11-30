#!/usr/bin/env python3
"""
Builds the real 2020 forest baseline for product_db (design §2.2.4 "Loader thật", D127, issue #726) from
Natural Forests of the World 2020 and Forest Typology (ForTy) 2020 on Google Earth Engine, and writes the SQL that
load-forest-baseline.sh loads into the V9 tables forest_baseline_area and forest_baseline_coverage.

Usage (Python 3.10+; an Earth Engine project registered for noncommercial use, see README.md):
    pip install -r requirements.txt
    earthengine authenticate
    python forest_baseline_to_sql.py --project <ee-project> > out/forest-baseline-nf2020v1-forty2020v1-a70-b40-daklak.sql

Classification (D127), per pixel:
    p_nf    = Natural Forests 2020, band B0
    p_forty = ForTy PrimaryForest + NaturallyRegeneratingForest (ForTy has no single natural-forest band)
    p_nf >= A and p_forty >= A              -> NATURAL_FOREST
    otherwise p_nf >= B or p_forty >= B     -> AMBIGUOUS
    everything else is not loaded           -> LOW_RISK inside the coverage
    A = 0.7, B = 0.4. Both datasets store probabilities as 0..250, so A = 175 and B = 100 on that scale.

Shapes:
- Classified at 30 m in EPSG:4326: Earth Engine resamples the 10 m probabilities to 30 m before the thresholds apply.
- Patches under 0.5 ha are dropped: a patch needs at least 6 connected 30 m pixels (6 x 900 m2 = 0.54 ha).
- Two layers are vectorised: NATURAL_FOREST areas, and AMBIGUOUS areas that cover every pixel >= B, the natural
  forest ones included. The check gives HIGH_RISK for any NATURAL_FOREST overlap and INCONCLUSIVE only when a plot
  overlaps AMBIGUOUS areas alone, so the labels are the same as with disjoint classes. The difference: a natural forest
  patch too small to keep still leaves its ground AMBIGUOUS instead of a LOW_RISK hole inside an AMBIGUOUS area.
- Edges are simplified (about 15 m, topology kept), coordinates rounded to 1e-6 deg, shapes made valid.
- The province is cut into 0.1 deg tiles so each Earth Engine request stays small; an area crossing a tile border is
  stored as one piece per tile, which the overlap check does not notice.

Coverage and clipping use the Đắk Lắk boundary of the V13 boundary set (free-gis-data-34-2025-07, read from
../demo/province-boundaries-free-gis-data-34-2025-07.sql), the same shape the province cross-check uses.
The committed repo holds this script only; the generated SQL is data and stays out of git (out/ is ignored).
"""
import argparse
import datetime
import re
import sys
import time
from pathlib import Path

import ee
import shapely
from shapely.geometry import box, mapping, shape
from shapely.validation import make_valid

NATURAL_FORESTS = "projects/nature-trace/assets/forest_typology/natural_forest_2020_v1_0_collection"
FORTY = "projects/nature-trace/assets/forest_typology/forest_typology_2020_v1_0_collection"

THRESHOLD_A = 0.7
THRESHOLD_B = 0.4
PROBABILITY_SCALE = 250
SCALE_M = 30
MIN_PATCH_PIXELS = 6
SIMPLIFY_DEG = 0.00015  # about 16 m at 12-14 deg N
PRECISION_DEG = 1e-6
TILE_DEG = 0.1
INSERT_BATCH = 200

PROVINCES = {
    # province enum -> (dataset version suffix, coverage id)
    "DAK_LAK": ("daklak", "dak-lak"),
}
BOUNDARY_SET = "free-gis-data-34-2025-07"
BOUNDARY_SQL = Path(__file__).resolve().parent.parent / "demo" / f"province-boundaries-{BOUNDARY_SET}.sql"


def dataset_version(province):
    suffix = PROVINCES[province][0]
    return f"nf2020v1-forty2020v1-a{round(THRESHOLD_A * 100)}-b{round(THRESHOLD_B * 100)}-{suffix}"


def province_boundary_wkt(province):
    """The province's MULTIPOLYGON exactly as V13's boundary set stores it (longitude latitude)."""
    text = BOUNDARY_SQL.read_text(encoding="utf-8")
    match = re.search(r"'" + province + r"', ST_GeomFromText\('(MULTIPOLYGON\(.*?\)\))'", text)
    if not match:
        sys.exit(f"{province} not found in {BOUNDARY_SQL}")
    return match.group(1)


def classified_layers():
    """(NATURAL_FOREST mask, AMBIGUOUS mask) at 30 m, patches under MIN_PATCH_PIXELS removed."""
    a = THRESHOLD_A * PROBABILITY_SCALE
    b = THRESHOLD_B * PROBABILITY_SCALE
    p_nf = ee.ImageCollection(NATURAL_FORESTS).mosaic().select("B0")
    forty = ee.ImageCollection(FORTY).mosaic()
    p_forty = forty.select("PrimaryForest").add(forty.select("NaturallyRegeneratingForest"))

    natural = p_nf.gte(a).And(p_forty.gte(a))
    at_least_b = p_nf.gte(b).Or(p_forty.gte(b))

    def patches(mask):
        m = mask.rename("cls").toByte().reproject(crs="EPSG:4326", scale=SCALE_M).selfMask()
        kept = m.connectedPixelCount(maxSize=MIN_PATCH_PIXELS + 2, eightConnected=True).gte(MIN_PATCH_PIXELS)
        return m.updateMask(kept)

    return patches(natural), patches(at_least_b)


def vectorise(image, region, attempt=1):
    """Polygons of the image's unmasked pixels inside region (a shapely geometry); splits on the 5000-feature cap."""
    ee_region = ee.Geometry(mapping(region), None, False)
    vectors = image.reduceToVectors(geometry=ee_region, crs="EPSG:4326", scale=SCALE_M, geometryType="polygon",
                                    eightConnected=False, maxPixels=1e10)
    try:
        features = vectors.getInfo()["features"]
    except ee.EEException as e:
        message = str(e)
        if "5000" in message or "too many" in message.lower() or "memory" in message.lower():
            minx, miny, maxx, maxy = region.bounds
            midx, midy = (minx + maxx) / 2, (miny + maxy) / 2
            quads = [box(minx, miny, midx, midy), box(midx, miny, maxx, midy),
                     box(minx, midy, midx, maxy), box(midx, midy, maxx, maxy)]
            return [g for q in quads if not (part := region.intersection(q)).is_empty
                    for g in vectorise(image, part)]
        if attempt < 4:
            time.sleep(2 ** attempt)
            return vectorise(image, region, attempt + 1)
        raise
    return [shape(f["geometry"]) for f in features]


def clean(geometry, region):
    """Clipped to region, simplified, rounded and valid; only polygon parts."""
    g = geometry.intersection(region)
    if g.is_empty:
        return []
    g = g.simplify(SIMPLIFY_DEG, preserve_topology=True)
    g = shapely.set_precision(g, PRECISION_DEG)
    g = make_valid(g)
    parts = []
    for part in getattr(g, "geoms", [g]):
        if part.geom_type == "Polygon" and not part.is_empty:
            parts.append(part)
        elif part.geom_type in ("MultiPolygon", "GeometryCollection"):
            parts.extend(clean(part, region))
    return parts


def wkt(geometry):
    return shapely.to_wkt(geometry, rounding_precision=6, trim=True)


def sql_string(text):
    return "'" + text.replace("'", "''") + "'"


def tiles(boundary):
    minx, miny, maxx, maxy = boundary.bounds
    row = 0
    y = miny
    while y < maxy:
        col = 0
        x = minx
        while x < maxx:
            piece = boundary.intersection(box(x, y, x + TILE_DEG, y + TILE_DEG))
            if not piece.is_empty:
                yield f"r{row:02d}c{col:02d}", piece
            x += TILE_DEG
            col += 1
        y += TILE_DEG
        row += 1


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--project", required=True, help="Earth Engine Cloud project id")
    parser.add_argument("--province", default="DAK_LAK", choices=sorted(PROVINCES))
    args = parser.parse_args()

    ee.Initialize(project=args.project)
    version = dataset_version(args.province)
    coverage_id = PROVINCES[args.province][1]
    boundary_wkt = province_boundary_wkt(args.province)
    boundary = make_valid(shapely.from_wkt(boundary_wkt))
    natural, ambiguous = classified_layers()

    rows = []  # (baseline_area_id, forest_class, wkt)
    all_tiles = list(tiles(boundary))
    for index, (tile_id, region) in enumerate(all_tiles, 1):
        for forest_class, prefix, image in (("NATURAL_FOREST", "nf", natural), ("AMBIGUOUS", "amb", ambiguous)):
            n = 0
            for polygon in vectorise(image, region):
                for part in clean(polygon, region):
                    n += 1
                    rows.append((f"{prefix}-{tile_id}-{n:05d}", forest_class, wkt(part)))
        print(f"tile {index}/{len(all_tiles)} {tile_id}: {len(rows)} areas so far", file=sys.stderr)

    out = sys.stdout
    # the SQL is UTF-8 with LF whatever the console uses (Windows defaults to cp1252)
    out.reconfigure(encoding="utf-8", newline="\n")
    generated = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%d %H:%M UTC")
    out.write(f"""-- Real 2020 forest baseline {version} (design §2.2.4 "Loader thật", D127, issue #726).
-- Generated {generated} by scripts/forest-baseline/forest_baseline_to_sql.py. Not a Flyway migration.
-- Sources (CC-BY 4.0):
--   Natural Forests of the World 2020, {NATURAL_FORESTS} (B0). This dataset is produced by Google.
--   Forest Typology (ForTy) 2020 v1.0, {FORTY} (PrimaryForest + NaturallyRegeneratingForest).
-- NATURAL_FOREST: both >= {THRESHOLD_A}; AMBIGUOUS: either >= {THRESHOLD_B} (natural forest ground included).
-- {SCALE_M} m, patches >= {MIN_PATCH_PIXELS} pixels, clipped to {args.province} of {BOUNDARY_SET} (V13).
-- Geometry: SRID 4326, WKT in longitude latitude, inserted with 'axis-order=long-lat' like the plots.
-- Re-running replaces only this dataset version's rows. Areas: {len(rows)}.
SET NAMES utf8mb4;
START TRANSACTION;
DELETE FROM forest_baseline_area WHERE dataset_version = {sql_string(version)};
DELETE FROM forest_baseline_coverage WHERE dataset_version = {sql_string(version)};
INSERT INTO forest_baseline_coverage (dataset_version, coverage_id, extent)
VALUES ({sql_string(version)}, {sql_string(coverage_id)},
        ST_GeomFromText({sql_string(boundary_wkt)}, 4326, 'axis-order=long-lat'));
""")
    for start in range(0, len(rows), INSERT_BATCH):
        batch = rows[start:start + INSERT_BATCH]
        values = ",\n".join(
            f"({sql_string(version)}, {sql_string(area_id)}, {sql_string(cls)}, "
            f"ST_GeomFromText({sql_string(geom)}, 4326, 'axis-order=long-lat'))"
            for area_id, cls, geom in batch)
        out.write("INSERT INTO forest_baseline_area (dataset_version, baseline_area_id, forest_class, geom) VALUES\n"
                  f"{values};\n")
    out.write("COMMIT;\n")
    print(f"{version}: {len(rows)} areas written", file=sys.stderr)


if __name__ == "__main__":
    main()
