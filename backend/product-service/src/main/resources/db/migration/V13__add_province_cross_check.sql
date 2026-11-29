-- Origin province cross-check (design §2.2.2/§2.2.3, issue #141). Additive only.
--
-- The seller's declared_province is compared with the provinces the plot geometry intersects, using the 34-province
-- boundaries after Resolution 202/2025/QH15 (Free-GIS-Data, synced from GSO). The boundaries are held locally per
-- dataset version and loaded by backend/scripts/demo/load-province-boundaries.sh, not by Flyway, so nothing here
-- seeds them. A plot no boundary of the active dataset
-- touches gets no result, so an empty or partial load never reads as a mismatch.
-- The result is a review signal only: it never blocks a registration and never touches listing_plot copies.
CREATE TABLE province_boundary
(
    dataset_version VARCHAR(100) NOT NULL,
    province        VARCHAR(50)  NOT NULL,
    geom            GEOMETRY     NOT NULL SRID 4326,

    PRIMARY KEY (dataset_version, province),
    SPATIAL INDEX sidx_province_boundary_geom (geom)
);

-- Latest answer for the current geometry and declared province; FALSE also when no check could answer.
ALTER TABLE plot_registry_entry
    ADD COLUMN province_mismatch_flag BOOLEAN NOT NULL DEFAULT FALSE;

-- Append-only record of every cross-check applied to a plot: the geometry (by hash) and declared province that were
-- compared, the dataset version, and the provinces the geometry intersects. The plot row only keeps the latest flag.
CREATE TABLE plot_province_check
(
    check_id           BIGINT       NOT NULL AUTO_INCREMENT,
    registry_entry_id  VARCHAR(255) NOT NULL,
    geometry_hash      CHAR(64)     NOT NULL,
    dataset_version    VARCHAR(100) NOT NULL,
    declared_province  VARCHAR(50)  NOT NULL,
    matched_provinces  JSON         NOT NULL,
    province_mismatch  BOOLEAN      NOT NULL,
    checked_at         DATETIME(6)  NOT NULL,

    PRIMARY KEY (check_id),
    INDEX idx_plot_province_check_entry (registry_entry_id, checked_at),
    CONSTRAINT fk_plot_province_check_entry
        FOREIGN KEY (registry_entry_id) REFERENCES plot_registry_entry (registry_entry_id)
);
