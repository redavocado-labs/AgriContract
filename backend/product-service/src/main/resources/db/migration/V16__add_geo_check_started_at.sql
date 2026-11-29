-- Geo check timeout counts from when the current check started (design §2.2.4, D127, issue #726). Additive only.
--
-- Registration and a shape edit set geo_check_started_at to now, as they already do imported_at. The real forest
-- baseline loader also resets live UNVERIFIED plots inside its new coverage to PENDING with geo_check_started_at = now,
-- so an old plot gets a full geoVerificationTimeoutHours for the forest check instead of timing out again at once.
-- Existing rows start from imported_at, which is when their current check started.
ALTER TABLE plot_registry_entry
    ADD COLUMN geo_check_started_at DATETIME(6) NULL;

UPDATE plot_registry_entry
SET geo_check_started_at = imported_at;

ALTER TABLE plot_registry_entry
    MODIFY COLUMN geo_check_started_at DATETIME(6) NOT NULL,
    ADD INDEX idx_plot_registry_status_geo_check_started (geo_verification_status, geo_check_started_at);
