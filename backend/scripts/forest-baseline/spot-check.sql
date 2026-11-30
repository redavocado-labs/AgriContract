-- Spot check of a loaded forest baseline (#726 acceptance): known forest and known coffee locations must get the
-- expected label. Uses the same tests as the forest check (ForestBaselineRepositoryImpl): ST_Within a coverage extent,
-- then ST_Intersects with the areas; any NATURAL_FOREST -> HIGH_RISK, only AMBIGUOUS -> INCONCLUSIVE, none -> LOW_RISK.
-- load-forest-baseline.sh spot-check sets @dataset_version and runs this file. Every row must show ok = 1.
--
-- Points (longitude latitude, WGS84):
--   Yok Đôn National Park core (dry dipterocarp forest)                   -> HIGH_RISK
--   Chư Yang Sin National Park core (montane evergreen forest)            -> HIGH_RISK
--   coffee near Buôn Hồ, Ea Drăng (Ea H'leo), Dray Bhăng (Cư Kuin) and
--   Hòa Thắng (Buôn Ma Thuột): ForTy TreeCropsAndAgroforestry ~1.0 and no
--   natural-forest probability within 100 m, checked on Earth Engine     -> LOW_RISK
--   Buôn Ma Thuột city centre                                             -> LOW_RISK
--   Đà Lạt (Lâm Đồng, outside the Đắk Lắk coverage)                       -> NO_COVERAGE (the plot stays PENDING)
SET NAMES utf8mb4;

WITH spot (name, wkt, expected) AS (
    SELECT 'Yok Don NP', 'POINT(107.70 12.95)', 'HIGH_RISK'
    UNION ALL SELECT 'Chu Yang Sin NP', 'POINT(108.45 12.40)', 'HIGH_RISK'
    UNION ALL SELECT 'coffee Buon Ho', 'POINT(108.26905 12.88305)', 'LOW_RISK'
    UNION ALL SELECT 'coffee Ea Drang', 'POINT(108.19925 13.17303)', 'LOW_RISK'
    UNION ALL SELECT 'coffee Dray Bhang', 'POINT(108.13807 12.54322)', 'LOW_RISK'
    UNION ALL SELECT 'coffee Hoa Thang', 'POINT(108.09792 12.62326)', 'LOW_RISK'
    UNION ALL SELECT 'Buon Ma Thuot centre', 'POINT(108.04 12.67)', 'LOW_RISK'
    UNION ALL SELECT 'Da Lat (outside)', 'POINT(108.44 11.94)', 'NO_COVERAGE'
),
labelled AS (
    SELECT s.name, s.expected,
           CASE
               WHEN NOT EXISTS (SELECT 1 FROM forest_baseline_coverage c
                                WHERE c.dataset_version = @dataset_version
                                  AND ST_Within(ST_GeomFromText(s.wkt, 4326, 'axis-order=long-lat'), c.extent))
                   THEN 'NO_COVERAGE'
               WHEN EXISTS (SELECT 1 FROM forest_baseline_area a
                            WHERE a.dataset_version = @dataset_version AND a.forest_class = 'NATURAL_FOREST'
                              AND ST_Intersects(a.geom, ST_GeomFromText(s.wkt, 4326, 'axis-order=long-lat')))
                   THEN 'HIGH_RISK'
               WHEN EXISTS (SELECT 1 FROM forest_baseline_area a
                            WHERE a.dataset_version = @dataset_version AND a.forest_class = 'AMBIGUOUS'
                              AND ST_Intersects(a.geom, ST_GeomFromText(s.wkt, 4326, 'axis-order=long-lat')))
                   THEN 'INCONCLUSIVE'
               ELSE 'LOW_RISK'
           END AS label
    FROM spot s
)
SELECT name, expected, label, label = expected AS ok FROM labelled;
