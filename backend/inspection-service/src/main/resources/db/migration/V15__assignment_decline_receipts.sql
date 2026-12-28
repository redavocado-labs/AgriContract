CREATE TABLE level1_5_assignment_decline_receipt (
    inspector_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    idempotency_key CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    commission_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    reason VARCHAR(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL,
    completed_at TIMESTAMP(6) NULL,
    PRIMARY KEY (inspector_id, idempotency_key)
);
