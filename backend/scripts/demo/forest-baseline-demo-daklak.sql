-- =====================================================================================================================
-- DEMO DATA — NOT ForTy 2020 / Natural Forests 2020. Do not use outside the demo / test stack. (#725, design §2.3c)
-- =====================================================================================================================
-- A made-up 2020 forest baseline around the demo area near Buôn Ma Thuột, Đắk Lắk, so a plot drawn there gets a real
-- forest-baseline answer instead of timing out to UNVERIFIED, and UC11 / UC12 can be shown. The shapes are invented
-- rectangles, not forest. The real loader (Earth Engine export) is #726.
--
-- Loaded by scripts/demo/load-demo-forest-baseline.sh into product_db, with product-service running with
--   PLOT_FOREST_BASELINE_DATASET_VERSION=demo-daklak-v1   (compose.demo.yml)
-- Not a Flyway migration: production databases never get it. Re-running replaces the demo rows only.
--
-- Geometry: SRID 4326, inserted with 'axis-order=long-lat' exactly like plot_registry_entry stores plots, so the
-- WKT below reads (longitude latitude).
--
-- What a plot drawn on the demo map gets:
--   inside demo-nf-north or demo-nf-west  -> HIGH_RISK     (NATURAL_FOREST)
--   inside demo-ambiguous-east only       -> INCONCLUSIVE  (AMBIGUOUS)
--   elsewhere inside demo-daklak-bmt      -> LOW_RISK      (covered, no forest area)
--   outside the coverage                  -> no result; stays PENDING until the timeout makes it UNVERIFIED
-- =====================================================================================================================

DELETE FROM forest_baseline_area WHERE dataset_version = 'demo-daklak-v1';
DELETE FROM forest_baseline_coverage WHERE dataset_version = 'demo-daklak-v1';

-- Coverage: about 44 km x 39 km around Buôn Ma Thuột (107.90–108.30 E, 12.50–12.85 N).
INSERT INTO forest_baseline_coverage (dataset_version, coverage_id, extent)
VALUES ('demo-daklak-v1', 'demo-daklak-bmt',
        ST_GeomFromText('POLYGON((107.90 12.50, 108.30 12.50, 108.30 12.85, 107.90 12.85, 107.90 12.50))',
                        4326, 'axis-order=long-lat'));

-- Two "natural forest" blocks and one "ambiguous" (intercropping / class boundary) block, all inside the coverage
-- and clear of the city centre (108.04 E, 12.67 N), where demo plots default to LOW_RISK.
INSERT INTO forest_baseline_area (dataset_version, baseline_area_id, forest_class, geom)
VALUES ('demo-daklak-v1', 'demo-nf-north', 'NATURAL_FOREST',
        ST_GeomFromText('POLYGON((108.10 12.72, 108.14 12.72, 108.14 12.76, 108.10 12.76, 108.10 12.72))',
                        4326, 'axis-order=long-lat')),
       ('demo-daklak-v1', 'demo-nf-west', 'NATURAL_FOREST',
        ST_GeomFromText('POLYGON((107.95 12.60, 107.98 12.60, 107.98 12.63, 107.95 12.63, 107.95 12.60))',
                        4326, 'axis-order=long-lat')),
       ('demo-daklak-v1', 'demo-ambiguous-east', 'AMBIGUOUS',
        ST_GeomFromText('POLYGON((108.15 12.62, 108.18 12.62, 108.18 12.65, 108.15 12.65, 108.15 12.62))',
                        4326, 'axis-order=long-lat'));
