-- Re-check UNVERIFIED plots against a newly loaded forest baseline (design §2.2.4 "Kiểm lại lô UNVERIFIED", D127, #726).
--
-- Run it AFTER product-service runs with plot.forest-baseline.dataset-version = @dataset_version (the new version):
-- a plot sent back to PENDING before the switch would be checked against the old version, or time out again.
-- load-forest-baseline.sh recheck sets @dataset_version and runs this file.
--
-- Only live plots that are UNVERIFIED (no answer yet, never a seller's fault) and lie wholly inside the new coverage
-- (ST_Within, exactly as the forest check tests coverage) go back to PENDING. geo_check_started_at = now gives them the
-- full geoVerificationTimeoutHours again; geo_check_attempted_at = NULL puts them at the front of the check queue.
-- CHECKED plots are not re-checked. Apart from a shape edit this is the only UNVERIFIED -> PENDING path.
-- While PENDING a plot cannot back a new listing (a few minutes: the check job takes 200 plots a minute).
SET NAMES utf8mb4;

SELECT COUNT(*) INTO @coverages FROM forest_baseline_coverage WHERE dataset_version = @dataset_version;

UPDATE plot_registry_entry p
SET p.geo_verification_status = 'PENDING',
    p.geo_check_started_at    = UTC_TIMESTAMP(6),
    p.geo_check_attempted_at  = NULL
WHERE p.geo_verification_status = 'UNVERIFIED'
  AND p.deleted_at IS NULL
  AND EXISTS (SELECT 1
              FROM forest_baseline_coverage c
              WHERE c.dataset_version = @dataset_version
                AND ST_Within(p.geo_json, c.extent));

SELECT @dataset_version AS dataset_version, @coverages AS coverages, ROW_COUNT() AS plots_back_to_pending;
