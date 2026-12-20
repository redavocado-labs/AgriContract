-- When the current geo check finished (#901, getMyPlot MyPlotDetail.geoCheck.checkedAt). Additive only.
--
-- Set when a plot leaves PENDING: the forest baseline result (CHECKED) or the timeout (UNVERIFIED). A shape edit
-- starts a new check and clears it. Only read while the plot is not PENDING, so a row the forest baseline loader
-- sends back to PENDING may keep the old value until its new check finishes.
ALTER TABLE plot_registry_entry
    ADD COLUMN geo_checked_at DATETIME(6) NULL;

-- CHECKED rows: the stored check of their current shape.
UPDATE plot_registry_entry p
SET p.geo_checked_at = (SELECT MAX(c.checked_at)
                        FROM plot_geo_risk_check c
                        WHERE c.registry_entry_id = p.registry_entry_id
                          AND c.geometry_hash = p.geometry_hash)
WHERE p.geo_verification_status = 'CHECKED';

-- UNVERIFIED rows (and CHECKED rows without a stored check): the timeout left no record of when it ran, so the last
-- time the check picked the plot up, or when the check started, is the best known time.
UPDATE plot_registry_entry
SET geo_checked_at = COALESCE(geo_check_attempted_at, geo_check_started_at)
WHERE geo_verification_status <> 'PENDING'
  AND geo_checked_at IS NULL;
