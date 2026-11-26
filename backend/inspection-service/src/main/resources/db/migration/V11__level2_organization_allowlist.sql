-- Reusable organization decisions are managed by the platform, never by ad-hoc commissioning.
CREATE TABLE level2_inspector_allowlist (
    org VARCHAR(255) NOT NULL PRIMARY KEY,
    verification_type VARCHAR(20) NOT NULL,
    verification_reference VARCHAR(255) NULL,
    verified_by_arbitrator_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL,
    verified_at TIMESTAMP(6) NULL,
    CONSTRAINT chk_l2_allowlist_type CHECK (verification_type IN ('HARDCODED_MAJOR', 'BOA_VERIFIED')),
    CONSTRAINT chk_l2_allowlist_evidence CHECK (verification_type = 'HARDCODED_MAJOR' OR
        (verification_reference IS NOT NULL AND CHAR_LENGTH(TRIM(verification_reference)) > 0
         AND verified_by_arbitrator_id IS NOT NULL AND verified_at IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;
