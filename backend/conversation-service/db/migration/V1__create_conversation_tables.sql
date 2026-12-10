-- conversation-service (D131, conversation-service-phase2-design.md §2, §6).
-- Times are UTC.

-- Two kinds (D151): RFQ, the chat before an offer, one per (rfq_id, seller); CONTRACT, the chat of
-- one contract (conversation_contract). A CONTRACT conversation may keep the rfq_id its contract came
-- from as a reference, so the RFQ uniqueness is on rfq_key, which is NULL for CONTRACT rows.
CREATE TABLE conversation (
    conversation_id        CHAR(36)     NOT NULL,
    buyer_organization_id  CHAR(36)     NOT NULL,
    seller_organization_id CHAR(36)     NOT NULL,
    rfq_id                 CHAR(36)     NULL,
    kind                   VARCHAR(20)  NOT NULL,
    rfq_key                CHAR(36)     AS (IF(kind = 'RFQ', rfq_id, NULL)) STORED,
    seller_visible         BOOLEAN      NOT NULL,
    status                 VARCHAR(20)  NOT NULL DEFAULT 'OPEN',
    -- Last message sequence: the row is locked to number the next message.
    last_sequence          INT          NOT NULL DEFAULT 0,
    last_message_at        DATETIME(6)  NULL,
    -- last_sequence at the last conversation.chain_head_recorded (D151); CONTRACT conversations only.
    anchored_sequence      INT          NOT NULL DEFAULT 0,
    created_at             DATETIME(6)  NOT NULL,
    updated_at             DATETIME(6)  NOT NULL,
    PRIMARY KEY (conversation_id),
    UNIQUE KEY uk_conversation_rfq_seller (rfq_key, seller_organization_id),
    INDEX idx_conversation_rfq (rfq_id),
    INDEX idx_conversation_buyer (buyer_organization_id, last_message_at),
    INDEX idx_conversation_seller (seller_organization_id, last_message_at),
    CONSTRAINT ck_conversation_kind CHECK (kind IN ('RFQ', 'CONTRACT')),
    CONSTRAINT ck_conversation_status CHECK (status IN ('OPEN', 'READ_ONLY')),
    CONSTRAINT ck_conversation_rfq CHECK (kind <> 'RFQ' OR rfq_id IS NOT NULL)
);

-- A contract has exactly one conversation, and a CONTRACT conversation exactly one contract (D151). status is the last lifecycle state seen in
-- contract.* events, for the READ_ONLY rule (design §2.1).
CREATE TABLE conversation_contract (
    contract_id     CHAR(36)    NOT NULL,
    conversation_id CHAR(36)    NOT NULL,
    status          VARCHAR(30) NOT NULL,
    linked_at       DATETIME(6) NOT NULL,
    updated_at      DATETIME(6) NOT NULL,
    PRIMARY KEY (contract_id),
    UNIQUE KEY uk_conversation_contract_conversation (conversation_id),
    CONSTRAINT fk_conversation_contract_conversation FOREIGN KEY (conversation_id)
        REFERENCES conversation (conversation_id)
);

-- Insert-only evidence (D131, design §2.4). content_hash covers the message and prev_hash, the
-- content_hash of the message before it in the conversation (64 zeros for the first), so a
-- message inserted, changed or removed breaks the chain.
CREATE TABLE message (
    message_id             CHAR(36)      NOT NULL,
    conversation_id        CHAR(36)      NOT NULL,
    sequence               INT           NOT NULL,
    type                   VARCHAR(20)   NOT NULL,
    sender_user_id         CHAR(36)      NULL,
    sender_organization_id CHAR(36)      NULL,
    text                   TEXT          NULL,
    listing_id             CHAR(36)      NULL,
    system_event           VARCHAR(30)   NULL,
    contract_id            CHAR(36)      NULL,
    rfq_version            INT           NULL,
    match_score            VARCHAR(20)   NULL,
    content_hash           CHAR(64)      NOT NULL,
    prev_hash              CHAR(64)      NOT NULL,
    -- sendConversationMessage: the caller's Idempotency-Key and the hash of the request it came with.
    idempotency_key        CHAR(36)      NULL,
    request_hash           CHAR(64)      NULL,
    created_at             DATETIME(6)   NOT NULL,
    PRIMARY KEY (message_id),
    UNIQUE KEY uk_message_sequence (conversation_id, sequence),
    UNIQUE KEY uk_message_idempotency (conversation_id, sender_user_id, idempotency_key),
    CONSTRAINT fk_message_conversation FOREIGN KEY (conversation_id)
        REFERENCES conversation (conversation_id),
    CONSTRAINT ck_message_type CHECK (type IN ('TEXT', 'LISTING_CARD', 'AUTO_INTRODUCTION', 'SYSTEM'))
);

CREATE TRIGGER trg_message_no_update BEFORE UPDATE ON message
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'message is insert-only';

CREATE TRIGGER trg_message_no_delete BEFORE DELETE ON message
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'message is insert-only';

-- Unread counts per person (design §3). Moves forward only.
CREATE TABLE conversation_read_marker (
    conversation_id    CHAR(36)    NOT NULL,
    user_id            CHAR(36)    NOT NULL,
    last_read_sequence INT         NOT NULL,
    updated_at         DATETIME(6) NOT NULL,
    PRIMARY KEY (conversation_id, user_id),
    CONSTRAINT fk_read_marker_conversation FOREIGN KEY (conversation_id)
        REFERENCES conversation (conversation_id)
);

-- What this service has learnt about RFQs from rfq.* events: OPEN/CLOSED for the READ_ONLY rule
-- and the latest version. The owner is never taken from here: it is asked of rfq-service (D150).
CREATE TABLE rfq_reference (
    rfq_id                CHAR(36)    NOT NULL,
    buyer_organization_id CHAR(36)    NOT NULL,
    status                VARCHAR(10) NOT NULL,
    latest_version        INT         NOT NULL,
    updated_at            DATETIME(6) NOT NULL,
    PRIMARY KEY (rfq_id),
    CONSTRAINT ck_rfq_reference_status CHECK (status IN ('OPEN', 'CLOSED'))
);

-- Read-audit of every staff read during a dispute (design §2.4, data-governance §8). Insert-only.
CREATE TABLE staff_read_audit (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    conversation_id     CHAR(36)     NOT NULL,
    staff_user_id       CHAR(36)     NOT NULL,
    staff_roles         VARCHAR(100) NOT NULL,
    reason              VARCHAR(500) NOT NULL,
    open_dispute_contract_ids JSON   NOT NULL,
    after_sequence      INT          NULL,
    before_sequence     INT          NULL,
    max_messages        INT          NOT NULL,
    read_at             DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_staff_read_audit_conversation (conversation_id, read_at)
);

CREATE TRIGGER trg_staff_read_audit_no_update BEFORE UPDATE ON staff_read_audit
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'staff_read_audit is insert-only';

CREATE TRIGGER trg_staff_read_audit_no_delete BEFORE DELETE ON staff_read_audit
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'staff_read_audit is insert-only';
