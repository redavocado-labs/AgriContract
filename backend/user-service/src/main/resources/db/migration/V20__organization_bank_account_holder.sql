-- #884, user-service design §10.6c (D142, D172): the account holder name the bank returned for an organization's
-- account, and the change of that account by requestProfileChange. Additive only. V19 is the consent ledger (#851).

-- NULL for an application submitted, or an organization approved, before the bank lookup existed.
ALTER TABLE organization_application
    ADD COLUMN bank_account_holder_name VARCHAR(200) NULL AFTER bank_account_number;

ALTER TABLE organization
    ADD COLUMN bank_account_holder_name VARCHAR(200) NULL AFTER bank_account_number;

ALTER TABLE organization_review
    DROP CHECK chk_organization_review_kind,
    ADD CONSTRAINT chk_organization_review_kind
        CHECK (kind IN ('APPLICATION', 'AUTHORIZATION', 'REPRESENTATIVE_CHANGE', 'REPRESENTATIVE_REQUEST',
                        'PROFILE_CHANGE'));

-- requestProfileChange: the new bank account, used only after two OPERATORs approved the review. One open change per
-- organization.
CREATE TABLE organization_profile_change
(
    change_id                CHAR(36)     NOT NULL,
    review_id                CHAR(36)     NOT NULL,
    organization_id          CHAR(36)     NOT NULL,
    requested_by_user_id     VARCHAR(255) NOT NULL,
    bank_code                VARCHAR(20)  NOT NULL,
    bank_account_number      VARCHAR(19)  NOT NULL,
    bank_account_holder_name VARCHAR(200) NOT NULL,
    requested_at             DATETIME(6)  NOT NULL,

    PRIMARY KEY (change_id),
    UNIQUE KEY uk_organization_profile_change_review (review_id),
    INDEX idx_organization_profile_change_organization (organization_id)
);
