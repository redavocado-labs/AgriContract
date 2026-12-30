-- Toggleable consents (#851, D136, user-service design §12). Append-only: every grant or withdrawal is a new row, and
-- the current state of a consent is its newest row. organization_id is set for the consents that belong to an
-- organization (RFQ, LISTING, CONTRACT) and null for a person's own (terms of use, tax lookup). The wording itself lives
-- in consent-statements.json; the row keeps its version and hash. No foreign keys: the rows are evidence and outlive
-- what they point to.
CREATE TABLE consent_record
(
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    consent_record_id CHAR(36)     NOT NULL,
    code              VARCHAR(40)  NOT NULL,
    scope_type        VARCHAR(30)  NOT NULL,
    -- "platform", a tax code, or the RFQ, listing or contract id
    scope_id          VARCHAR(64)  NOT NULL,
    action            VARCHAR(10)  NOT NULL,
    statement_version VARCHAR(20)  NOT NULL,
    statement_hash    CHAR(64)     NOT NULL,
    actor_user_id     VARCHAR(255) NOT NULL,
    organization_id   CHAR(36)     NULL,
    recorded_at       DATETIME(6)  NOT NULL,

    PRIMARY KEY (id),
    CONSTRAINT uk_consent_record UNIQUE (consent_record_id),
    INDEX idx_consent_record_scope (scope_id, code, scope_type, id),
    INDEX idx_consent_record_actor (actor_user_id, id),
    INDEX idx_consent_record_organization (organization_id, id),
    CONSTRAINT chk_consent_record_code CHECK (code IN ('TERMS_OF_USE', 'TAX_LOOKUP', 'RFQ_AUTO_INTRODUCTION',
                                                       'LISTING_AUTO_INTRODUCTION', 'SHARE_ORIGINAL_DOCUMENTS')),
    CONSTRAINT chk_consent_record_scope CHECK (scope_type IN ('PLATFORM', 'ORGANIZATION_APPLICATION', 'RFQ',
                                                              'LISTING', 'CONTRACT')),
    CONSTRAINT chk_consent_record_action CHECK (action IN ('GRANTED', 'WITHDRAWN'))
);
