-- #911: the business details of a profile, when it last entered the KYC queue, the history of KYC decisions and the
-- registered address of an organization. Additive only.

ALTER TABLE user_profiles
    -- the person behind the account (D132); organization_name stays the name they registered with
    ADD COLUMN full_name     VARCHAR(120)  NULL,
    ADD COLUMN tax_code      VARCHAR(14)   NULL,
    ADD COLUMN business_type VARCHAR(16)   NULL,
    ADD COLUMN province      VARCHAR(100)  NULL,
    ADD COLUMN about         VARCHAR(1000) NULL,
    -- registration, or the last resubmission after a rejection: the order of the KYC queue
    ADD COLUMN kyc_submitted_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    ADD CONSTRAINT chk_user_profiles_business_type
        CHECK (business_type IN ('COMPANY', 'COOPERATIVE', 'HOUSEHOLD', 'INDIVIDUAL')),
    ADD INDEX idx_user_profiles_tax_code (tax_code);

UPDATE user_profiles p
    LEFT JOIN (SELECT user_id, MAX(resubmitted_at) AS resubmitted_at FROM kyc_resubmission GROUP BY user_id) r
        ON r.user_id = p.user_id
SET p.kyc_submitted_at = COALESCE(r.resubmitted_at, p.created_at),
    p.updated_at       = p.updated_at;

-- Append-only: every verify and reject, in the transaction of the decision. The profile keeps only the latest one.
CREATE TABLE kyc_decision
(
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    user_id    VARCHAR(255) NOT NULL,
    decision   VARCHAR(20)  NOT NULL,
    actor_id   VARCHAR(255) NOT NULL,
    reason     TEXT         NULL,
    decided_at DATETIME(6)  NOT NULL,

    PRIMARY KEY (id),
    INDEX idx_kyc_decision_user (user_id, decided_at),
    CONSTRAINT chk_kyc_decision_decision CHECK (decision IN ('VERIFIED', 'REJECTED'))
);

-- The one decision each profile still remembers. PENDING with a decision was rejected and then resubmitted, which
-- cleared the reason. Staff profiles are VERIFIED by the ADMIN who created them, which is no KYC decision.
INSERT INTO kyc_decision (user_id, decision, actor_id, reason, decided_at)
SELECT user_id, IF(verification_status = 'VERIFIED', 'VERIFIED', 'REJECTED'), verified_by_actor_id, rejection_reason,
       verified_at
FROM user_profiles
WHERE verified_at IS NOT NULL AND verified_by_actor_id IS NOT NULL AND role IN ('BUYER', 'SELLER');

-- Organizations approved before #911 have no address. As for a new approval: the address of the profile whose
-- application created the organization.
UPDATE organization o
    JOIN organization_application a ON a.tax_code = o.tax_code AND a.status = 'APPROVED'
    JOIN user_profiles p ON p.user_id = a.applicant_user_id
SET o.address = LEFT(TRIM(p.address), 500)
WHERE o.address IS NULL AND TRIM(COALESCE(p.address, '')) <> ''
  AND NOT EXISTS (SELECT 1 FROM (SELECT tax_code, status, decided_at FROM organization_application) earlier
                  WHERE earlier.tax_code = a.tax_code AND earlier.status = 'APPROVED'
                    AND earlier.decided_at < a.decided_at);
