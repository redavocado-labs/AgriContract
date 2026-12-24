-- #836, user-service design §10.1, §10.5-§10.7 (D132): organizations, applications by tax code, the OPERATOR
-- maker-checker review queue, membership and the audit trail. Additive only.

-- Written when two OPERATORs approve the first application of a tax code. tax_code is UNIQUE, so two approvals of
-- the same tax code at once leave one organization and the other becomes a join.
CREATE TABLE organization
(
    organization_id               CHAR(36)     NOT NULL,
    tax_code                      VARCHAR(14)  NOT NULL,
    type                          VARCHAR(20)  NOT NULL,
    trading_role                  VARCHAR(10)  NOT NULL,
    legal_name                    VARCHAR(255) NOT NULL,
    address                       VARCHAR(500) NULL,
    status                        VARCHAR(20)  NOT NULL,
    legal_representative_name     VARCHAR(200) NULL,
    -- the representative's email as the applicant declared it (D149); NULL when the representative applied
    legal_representative_contact  VARCHAR(200) NULL,
    -- NULL while the representative has no account (design §10.5)
    legal_representative_user_id  VARCHAR(255) NULL,
    bank_code                     VARCHAR(20)  NULL,
    bank_account_number           VARCHAR(19)  NULL,
    created_at                    DATETIME(6)  NOT NULL,
    verified_at                   DATETIME(6)  NULL,

    PRIMARY KEY (organization_id),
    UNIQUE KEY uk_organization_tax_code (tax_code),
    CONSTRAINT chk_organization_type CHECK (type IN ('ENTERPRISE', 'HOUSEHOLD')),
    CONSTRAINT chk_organization_trading_role CHECK (trading_role IN ('BUYER', 'SELLER')),
    CONSTRAINT chk_organization_status CHECK (status IN ('PENDING_REVIEW', 'VERIFIED', 'REJECTED', 'SUSPENDED'))
);

-- submitOrganizationApplication. The applicant sees only their own rows; requested_permissions is a comma list of
-- TRADE, SIGN, ADMINISTER. confirmed_* record what the applicant confirmed (#842 Casso and #884 bank lookup fill
-- the looked-up names later).
CREATE TABLE organization_application
(
    application_id               CHAR(36)     NOT NULL,
    applicant_user_id            VARCHAR(255) NOT NULL,
    tax_code                     VARCHAR(14)  NOT NULL,
    organization_type            VARCHAR(20)  NOT NULL,
    trading_role                 VARCHAR(10)  NOT NULL,
    applicant_capacity           VARCHAR(30)  NOT NULL,
    legal_representative_name    VARCHAR(200) NULL,
    legal_representative_contact VARCHAR(200) NULL,
    requested_permissions        VARCHAR(40)  NOT NULL,
    authorization_expires_on     DATE         NULL,
    bank_code                    VARCHAR(20)  NOT NULL,
    bank_account_number          VARCHAR(19)  NOT NULL,
    confirmed_tax_lookup         BOOLEAN      NOT NULL,
    confirmed_bank_account       BOOLEAN      NOT NULL,
    status                       VARCHAR(30)  NOT NULL,
    -- JSON array of what the OPERATOR asked for, in plain words
    requested_documents          JSON         NOT NULL,
    rejection_reason             VARCHAR(1000) NULL,
    submitted_at                 DATETIME(6)  NOT NULL,
    decided_at                   DATETIME(6)  NULL,

    PRIMARY KEY (application_id),
    INDEX idx_organization_application_applicant (applicant_user_id, submitted_at),
    INDEX idx_organization_application_tax_code (tax_code),
    CONSTRAINT chk_organization_application_type CHECK (organization_type IN ('ENTERPRISE', 'HOUSEHOLD')),
    CONSTRAINT chk_organization_application_role CHECK (trading_role IN ('BUYER', 'SELLER')),
    CONSTRAINT chk_organization_application_capacity
        CHECK (applicant_capacity IN ('LEGAL_REPRESENTATIVE', 'AUTHORIZED_PERSON')),
    CONSTRAINT chk_organization_application_status
        CHECK (status IN ('SUBMITTED', 'NEEDS_MORE_DOCUMENTS', 'APPROVED', 'REJECTED'))
);

-- The KYC documents (#748, kyc_document.document_id) attached to an application, in the order they were given.
CREATE TABLE organization_application_document
(
    application_id CHAR(36)  NOT NULL,
    document_id    CHAR(36)  NOT NULL,
    position       INT       NOT NULL,

    PRIMARY KEY (application_id, document_id),
    INDEX idx_organization_application_document_document (document_id)
);

-- The OPERATOR queue (listOrganizationReviews). proposal is the maker's OrganizationReviewProposal as JSON.
-- cancellation_reason: PROPOSER_LOCKED when the maker was locked while waiting for a checker (design §13.1).
CREATE TABLE organization_review
(
    review_id                CHAR(36)     NOT NULL,
    kind                     VARCHAR(30)  NOT NULL,
    stage                    VARCHAR(30)  NOT NULL,
    tax_code                 VARCHAR(14)  NOT NULL,
    application_id           CHAR(36)     NULL,
    applicant_user_id        VARCHAR(255) NULL,
    existing_organization_id CHAR(36)     NULL,
    maker_operator_id        VARCHAR(255) NULL,
    proposal                 JSON         NULL,
    proposed_at              DATETIME(6)  NULL,
    checker_operator_id      VARCHAR(255) NULL,
    checker_note             VARCHAR(1000) NULL,
    override_reason          VARCHAR(1000) NULL,
    cancellation_reason      VARCHAR(30)  NULL,
    created_at               DATETIME(6)  NOT NULL,
    decided_at               DATETIME(6)  NULL,
    version                  BIGINT       NOT NULL DEFAULT 0,

    PRIMARY KEY (review_id),
    UNIQUE KEY uk_organization_review_application (application_id),
    INDEX idx_organization_review_queue (stage, kind, created_at),
    INDEX idx_organization_review_maker (maker_operator_id, stage),
    CONSTRAINT chk_organization_review_kind
        CHECK (kind IN ('APPLICATION', 'AUTHORIZATION', 'REPRESENTATIVE_CHANGE', 'REPRESENTATIVE_REQUEST')),
    CONSTRAINT chk_organization_review_stage
        CHECK (stage IN ('WAITING_MAKER', 'WAITING_CHECKER', 'NEEDS_MORE_DOCUMENTS', 'ENHANCED_REVIEW', 'APPROVED',
                         'REJECTED'))
);

-- v1: one organization per account (design §10.1), so user_id is the key. The legal representative holds every
-- permission with no expiry; an authorized member's SIGN and ADMINISTER end after authorization_expires_at (23:59:59.999
-- of the letter's last day, Vietnam time).
CREATE TABLE organization_membership
(
    user_id                  VARCHAR(255) NOT NULL,
    organization_id          CHAR(36)     NOT NULL,
    legal_representative     BOOLEAN      NOT NULL,
    can_trade                BOOLEAN      NOT NULL,
    can_sign                 BOOLEAN      NOT NULL,
    can_administer           BOOLEAN      NOT NULL,
    authorization_expires_at DATETIME(6)  NULL,
    status                   VARCHAR(20)  NOT NULL,
    suspended_at             DATETIME(6)  NULL,
    suspension_reason        VARCHAR(1000) NULL,
    -- the review of the emergency suspension; a REPRESENTATIVE_CHANGE ends its suspensions when it is decided,
    -- unless a verified REPRESENTATIVE_REQUEST has taken the suspension over
    suspension_review_id     CHAR(36)     NULL,
    suspension_review_kind   VARCHAR(30)  NULL,
    joined_at                DATETIME(6)  NOT NULL,

    PRIMARY KEY (user_id),
    INDEX idx_organization_membership_organization (organization_id, status),
    INDEX idx_organization_membership_suspension_review (suspension_review_id),
    CONSTRAINT chk_organization_membership_status CHECK (status IN ('ACTIVE', 'SUSPENDED'))
);

-- design §10.7: append-only; the application only inserts. details: what changed, as JSON.
CREATE TABLE organization_audit_event
(
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    actor_id        VARCHAR(255) NOT NULL,
    actor_role      VARCHAR(30)  NOT NULL,
    action          VARCHAR(60)  NOT NULL,
    organization_id CHAR(36)     NULL,
    application_id  CHAR(36)     NULL,
    review_id       CHAR(36)     NULL,
    reason          VARCHAR(1000) NULL,
    details         JSON         NOT NULL,
    occurred_at     DATETIME(6)  NOT NULL,

    PRIMARY KEY (id),
    INDEX idx_organization_audit_organization (organization_id, occurred_at),
    INDEX idx_organization_audit_review (review_id, occurred_at),
    INDEX idx_organization_audit_actor (actor_id, occurred_at)
);

-- submitRepresentativeRequest (design §10.5): a legal representative without an account withdraws or denies an
-- authorization through the public form. Every valid request gets the same 202; the OPERATOR checks name and ID
-- against the business registration. organization_id is NULL when the tax code has no organization. member_user_id is
-- known when the request starts from a notice link (notice_token). document_ids: the stored letter and ID document.
CREATE TABLE organization_representative_request
(
    request_id          CHAR(36)     NOT NULL,
    review_id           CHAR(36)     NOT NULL,
    tax_code            VARCHAR(14)  NOT NULL,
    organization_id     CHAR(36)     NULL,
    representative_name VARCHAR(200) NOT NULL,
    contact             VARCHAR(200) NOT NULL,
    request_type        VARCHAR(30)  NOT NULL,
    member_name         VARCHAR(200) NULL,
    member_user_id      VARCHAR(255) NULL,
    document_ids        JSON         NOT NULL,
    received_at         DATETIME(6)  NOT NULL,

    PRIMARY KEY (request_id),
    UNIQUE KEY uk_organization_representative_request_review (review_id),
    CONSTRAINT chk_organization_representative_request_type
        CHECK (request_type IN ('REVOKE_AUTHORIZATION', 'DENY_AUTHORIZATION', 'SUSPEND_MEMBER'))
);

-- submitRepresentativeChange (design §10.5): the new business registration, reviewed by two OPERATORs. One open
-- change per organization.
CREATE TABLE organization_representative_change
(
    change_id                   CHAR(36)     NOT NULL,
    review_id                   CHAR(36)     NOT NULL,
    organization_id             CHAR(36)     NOT NULL,
    submitted_by_user_id        VARCHAR(255) NOT NULL,
    new_representative_name     VARCHAR(200) NOT NULL,
    new_representative_user_id  VARCHAR(255) NULL,
    new_representative_contact  VARCHAR(200) NULL,
    document_ids                JSON         NOT NULL,
    submitted_at                DATETIME(6)  NOT NULL,

    PRIMARY KEY (change_id),
    UNIQUE KEY uk_organization_representative_change_review (review_id),
    INDEX idx_organization_representative_change_organization (organization_id)
);

-- The single-use token of a notice's "Không phải tôi ủy quyền / Thu hồi ngay" link (organization_authority_notice
-- _requested.revokeLinkToken). Only its SHA-256 is kept; used_at is set by the first representative request that
-- carries it.
CREATE TABLE organization_notice_token
(
    token_hash      CHAR(64)     CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    organization_id CHAR(36)     NOT NULL,
    member_user_id  VARCHAR(255) NOT NULL,
    created_at      DATETIME(6)  NOT NULL,
    used_at         DATETIME(6)  NULL,

    PRIMARY KEY (token_hash)
);
