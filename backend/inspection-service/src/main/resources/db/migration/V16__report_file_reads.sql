ALTER TABLE inspection_report
    ADD COLUMN opened_by_operator_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN opened_at TIMESTAMP(6) NULL,
    ADD CONSTRAINT chk_report_opening CHECK ((opened_at IS NULL AND opened_by_operator_id IS NULL)
        OR (tier='LEVEL_2' AND opened_at IS NOT NULL AND opened_by_operator_id IS NOT NULL));

CREATE TABLE inspection_report_file_read_audit (
    read_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    report_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    file_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    actor_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    actor_role VARCHAR(16) NOT NULL,
    read_at TIMESTAMP(6) NOT NULL,
    INDEX idx_report_read_audit (report_id,read_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
