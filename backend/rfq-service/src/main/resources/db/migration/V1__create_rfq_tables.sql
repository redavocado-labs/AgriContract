-- rfq-service (D130, rfq-service design §2, §3, §4, §5, §7). Times are UTC.

-- The RFQ as it is now; the content of every version is in rfq_version.
CREATE TABLE rfq (
    rfq_id                 CHAR(36)     CHARACTER SET ascii NOT NULL,
    buyer_organization_id  CHAR(36)     CHARACTER SET ascii NOT NULL,
    created_by_user_id     CHAR(36)     CHARACTER SET ascii NOT NULL,
    copied_from_rfq_id     CHAR(36)     CHARACTER SET ascii NULL,
    status                 VARCHAR(10)  NOT NULL,
    close_reason           VARCHAR(20)  NULL,
    version                INT          NOT NULL,
    coffee_type            VARCHAR(10)  NOT NULL,
    created_at             DATETIME(6)  NOT NULL,
    published_at           DATETIME(6)  NULL,
    expires_at             DATETIME(6)  NULL,
    updated_at             DATETIME(6)  NULL,
    closed_at              DATETIME(6)  NULL,
    -- Highest version whose full match finished; less than version means the retry job owes a match.
    matched_version        INT          NOT NULL DEFAULT 0,
    PRIMARY KEY (rfq_id),
    INDEX idx_rfq_org_status_created (buyer_organization_id, status, created_at),
    INDEX idx_rfq_status_coffee (status, coffee_type),
    INDEX idx_rfq_status_expires (status, expires_at),
    CONSTRAINT chk_rfq_status CHECK (status IN ('DRAFT', 'OPEN', 'CLOSED')),
    CONSTRAINT chk_rfq_close_reason CHECK (close_reason IS NULL OR close_reason IN ('BUYER_CLOSED', 'EXPIRED')),
    CONSTRAINT chk_rfq_coffee_type CHECK (coffee_type IN ('ARABICA', 'ROBUSTA')),
    CONSTRAINT chk_rfq_version CHECK (version >= 1)
);

-- §2.2: the full content of each version (a DRAFT edit rewrites version 1).
CREATE TABLE rfq_version (
    rfq_id                           CHAR(36)       CHARACTER SET ascii NOT NULL,
    version                          INT            NOT NULL,
    coffee_type                      VARCHAR(10)    NOT NULL,
    max_moisture_percent             DECIMAL(5, 2)  NOT NULL,
    max_foreign_matter_percent       DECIMAL(5, 2)  NOT NULL,
    max_black_broken_beans_percent   DECIMAL(5, 2)  NOT NULL,
    quantity_kg                      DECIMAL(15, 3) NOT NULL,
    price_ceiling                    DECIMAL(13, 2) NOT NULL,
    source_province_codes            JSON           NOT NULL,
    need_by_date                     DATE           NOT NULL,
    require_eudr_pass                BOOLEAN        NOT NULL,
    note                             TEXT           NULL,
    created_at                       DATETIME(6)    NOT NULL,
    PRIMARY KEY (rfq_id, version),
    CONSTRAINT fk_rfq_version_rfq FOREIGN KEY (rfq_id) REFERENCES rfq (rfq_id) ON DELETE CASCADE
);

-- Serialises "at most 20 OPEN per organization" across concurrent publishes.
CREATE TABLE rfq_organization_lock (
    organization_id CHAR(36) CHARACTER SET ascii NOT NULL,
    PRIMARY KEY (organization_id)
);

-- §3.3: listings scoring at least 75 per (rfqId, rfqVersion, listingId), as scored.
CREATE TABLE rfq_match (
    rfq_id                      CHAR(36)       CHARACTER SET ascii NOT NULL,
    rfq_version                 INT            NOT NULL,
    listing_id                  CHAR(36)       CHARACTER SET ascii NOT NULL,
    listing_version_token       VARCHAR(255)   NOT NULL,
    seller_organization_id      CHAR(36)       CHARACTER SET ascii NOT NULL,
    score                       DECIMAL(16, 12) NOT NULL,
    criteria                    JSON           NOT NULL,
    listing                     JSON           NOT NULL,
    seller_reputation_score     INT            NULL,
    seller_reputation_locked    BOOLEAN        NOT NULL,
    scored_at                   DATETIME(6)    NOT NULL,
    PRIMARY KEY (rfq_id, rfq_version, listing_id),
    INDEX idx_rfq_match_score (rfq_id, rfq_version, score),
    CONSTRAINT fk_rfq_match_rfq FOREIGN KEY (rfq_id) REFERENCES rfq (rfq_id) ON DELETE CASCADE
);

-- §4: at most one automatic introduction per (rfqId, sellerOrganizationId), across all versions.
CREATE TABLE rfq_introduction (
    introduction_id        CHAR(36)     CHARACTER SET ascii NOT NULL,
    rfq_id                 CHAR(36)     CHARACTER SET ascii NOT NULL,
    rfq_version            INT          NOT NULL,
    seller_organization_id CHAR(36)     CHARACTER SET ascii NOT NULL,
    listing_id             CHAR(36)     CHARACTER SET ascii NOT NULL,
    score                  VARCHAR(20)  NOT NULL,
    introduced_at          DATETIME(6)  NOT NULL,
    PRIMARY KEY (introduction_id),
    CONSTRAINT uk_rfq_introduction_seller UNIQUE (rfq_id, seller_organization_id),
    CONSTRAINT fk_rfq_introduction_rfq FOREIGN KEY (rfq_id) REFERENCES rfq (rfq_id)
);

-- §5: one row per contract seen on contract.*; rfq_id only once contract.created named it. Stage never goes back.
CREATE TABLE rfq_contract_link (
    contract_id  CHAR(36)       CHARACTER SET ascii NOT NULL,
    rfq_id       CHAR(36)       CHARACTER SET ascii NULL,
    quantity_kg  DECIMAL(15, 3) NULL,
    stage        VARCHAR(10)    NOT NULL,
    updated_at   DATETIME(6)    NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (contract_id),
    INDEX idx_rfq_contract_link_rfq (rfq_id, stage),
    CONSTRAINT chk_rfq_contract_link_stage CHECK (stage IN ('OFFERED', 'SIGNED', 'ENDED'))
);

-- Idempotency-Key per actor and operation; request_hash refuses the same key for a different request.
CREATE TABLE idempotency_record (
    actor_id        CHAR(36)     CHARACTER SET ascii NOT NULL,
    operation       VARCHAR(32)  NOT NULL,
    idempotency_key CHAR(36)     CHARACTER SET ascii NOT NULL,
    request_hash    CHAR(64)     CHARACTER SET ascii NOT NULL,
    result_ref      VARCHAR(64)  CHARACTER SET ascii NULL,
    created_at      DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (actor_id, operation, idempotency_key)
);
