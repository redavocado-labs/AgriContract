-- UC11 field photo re-evaluation (design §2.3c, D104, issue #724). Additive only.
--
-- A HIGH_RISK or INCONCLUSIVE plot's owner sends a photo taken at the plot. product-service reads its EXIF GPS and
-- DateTimeOriginal itself; a photo that passes is stored through file-service like a cadastral extract (plot_file,
-- kind FIELD_PHOTO), and file.ready sets field_photo_verified_at. The risk label is never removed.
ALTER TABLE plot_registry_entry
    ADD COLUMN field_photo_verified_at DATETIME(6) NULL;

ALTER TABLE plot_file
    DROP CHECK chk_plot_file_kind,
    ADD CONSTRAINT chk_plot_file_kind CHECK (kind IN ('CADASTRAL_EXTRACT', 'FIELD_PHOTO'));

-- Every attempt, passed or refused, with what was read from the photo and why it was refused. A refused photo is not
-- stored anywhere; only this row says it was sent. The shape the photo was checked against (D113: the hash, and a
-- POINT's declared area, NULL for a POLYGON) decides whether its file.ready still verifies the plot: after a shape
-- change it does not.
CREATE TABLE plot_field_photo_attempt
(
    attempt_id        BIGINT       NOT NULL AUTO_INCREMENT,
    registry_entry_id VARCHAR(255) NOT NULL,
    seller_id         VARCHAR(255) NOT NULL,
    submitted_at      DATETIME(6)  NOT NULL,
    latitude          DECIMAL(9, 6) NULL,
    longitude         DECIMAL(9, 6) NULL,
    taken_at          DATETIME(6)  NULL,
    geometry_hash     CHAR(64)     NOT NULL,
    area_hectares     DECIMAL(10, 4) NULL,
    outcome           VARCHAR(30)  NOT NULL,
    file_id           CHAR(36)     NULL,

    PRIMARY KEY (attempt_id),
    INDEX idx_plot_field_photo_attempt_entry (registry_entry_id, submitted_at),
    CONSTRAINT fk_plot_field_photo_attempt_entry
        FOREIGN KEY (registry_entry_id) REFERENCES plot_registry_entry (registry_entry_id),
    CONSTRAINT chk_plot_field_photo_attempt_outcome
        CHECK (outcome IN ('ACCEPTED', 'PHOTO_GPS_MISSING', 'PHOTO_TOO_OLD', 'PHOTO_OUTSIDE_PLOT'))
);
