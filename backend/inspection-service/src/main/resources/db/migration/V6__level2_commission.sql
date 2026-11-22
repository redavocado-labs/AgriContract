CREATE TABLE level2_inspection_commission (
    commission_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    contract_id CHAR(36) NOT NULL,
    org VARCHAR(255) NOT NULL,
    intake_case_id VARCHAR(255) NULL,
    status VARCHAR(20) NOT NULL,
    requested_at TIMESTAMP(6) NOT NULL,
    case_id_confirmed_at TIMESTAMP(6) NULL,
    org_verification_type VARCHAR(20) NOT NULL,
    verification_reference VARCHAR(255) NULL,
    verified_by_arbitrator_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
    verified_at TIMESTAMP(6) NULL,
    UNIQUE KEY uk_l2_org_case (org, intake_case_id),
    CONSTRAINT chk_l2_verification_type CHECK (org_verification_type IN
        ('HARDCODED_MAJOR', 'BOA_VERIFIED', 'ARBITRATOR_AD_HOC')),
    CONSTRAINT chk_l2_verification_evidence CHECK (org_verification_type = 'HARDCODED_MAJOR' OR
        (verification_reference IS NOT NULL AND CHAR_LENGTH(TRIM(verification_reference)) > 0
         AND verified_by_arbitrator_id IS NOT NULL AND verified_at IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

ALTER TABLE inspection_report
    ADD CONSTRAINT fk_report_l2_commission FOREIGN KEY (commission_id)
        REFERENCES level2_inspection_commission (commission_id);
