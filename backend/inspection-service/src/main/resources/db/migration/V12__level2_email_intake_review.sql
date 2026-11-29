-- Additive #267 storage. V1-V11 and Level 1.5 constraints remain unchanged.
ALTER TABLE inspection_report
    ADD COLUMN received_at TIMESTAMP(6) NULL,
    ADD COLUMN reviewed_by_operator_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN reviewed_at TIMESTAMP(6) NULL,
    ADD COLUMN level2_file_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin
        GENERATED ALWAYS AS (CASE WHEN tier='LEVEL_2' THEN report_file_id ELSE NULL END) STORED,
    ADD UNIQUE KEY uk_l2_report_file (level2_file_id),
    ADD INDEX idx_l2_pending (tier,status,received_at,report_id);

CREATE TABLE level2_file_receipt (
    file_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    event_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    attached_confirmed_at TIMESTAMP(6) NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE level2_email_notice (
    event_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    source_json JSON NOT NULL,
    received_at TIMESTAMP(6) NOT NULL,
    handled_commission_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
    handled_by_operator_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
    handled_at TIMESTAMP(6) NULL,
    CONSTRAINT fk_l2_notice_commission FOREIGN KEY (handled_commission_id)
        REFERENCES level2_inspection_commission(commission_id),
    INDEX idx_l2_notice_received (received_at,event_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE level2_manual_report_file (
    file_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    commission_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    uploaded_by_operator_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    report_file_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    upload_status VARCHAR(10) NOT NULL,
    uploaded_at TIMESTAMP(6) NOT NULL,
    attached_confirmed_at TIMESTAMP(6) NULL,
    CONSTRAINT fk_l2_manual_commission FOREIGN KEY (commission_id)
        REFERENCES level2_inspection_commission(commission_id),
    CONSTRAINT chk_l2_manual_hash CHECK (REGEXP_LIKE(report_file_hash,'^[a-f0-9]{64}$','c'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

CREATE TABLE level2_intake_idempotency (
    actor_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    request_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    response_json JSON NULL,
    PRIMARY KEY (actor_id,idempotency_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

ALTER TABLE level2_inspection_commission
    ADD COLUMN case_id_confirmed_by_operator_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL;
