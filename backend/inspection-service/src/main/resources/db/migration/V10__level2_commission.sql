-- Unpublished #266 migration; merged V1-V9 remain unchanged.
CREATE TABLE level2_inspection_commission (
    commission_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    contract_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    milestone_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    breach_case_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    org VARCHAR(255) NOT NULL,
    buyer_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    seller_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    issue_type VARCHAR(8) NOT NULL,
    contested_by_role VARCHAR(6) NOT NULL,
    initiated_by_actor_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    request_event_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    request_email VARCHAR(254) NOT NULL,
    intake_case_id VARCHAR(255) NULL,
    status VARCHAR(20) NOT NULL,
    requested_at TIMESTAMP(6) NOT NULL,
    report_due_at TIMESTAMP(6) NOT NULL,
    case_id_confirmed_at TIMESTAMP(6) NULL,
    confirmed_at TIMESTAMP(6) NULL,
    open_slot TINYINT GENERATED ALWAYS AS (CASE WHEN status <> 'CONFIRMED' THEN 1 ELSE NULL END) STORED,
    UNIQUE KEY uk_l2_open_milestone (contract_id, milestone_id, open_slot),
    UNIQUE KEY uk_l2_org_case (org, intake_case_id),
    CONSTRAINT chk_l2_status CHECK (status IN ('REQUESTED','CASE_ID_CONFIRMED','REPORT_UNDER_REVIEW','CONFIRMED')),
    CONSTRAINT chk_l2_issue CHECK (issue_type IN ('QUALITY','QUANTITY')),
    CONSTRAINT chk_l2_contested_role CHECK (contested_by_role IN ('BUYER','SELLER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

ALTER TABLE inspection_report
    ADD CONSTRAINT fk_report_l2_commission FOREIGN KEY (commission_id)
        REFERENCES level2_inspection_commission (commission_id);
