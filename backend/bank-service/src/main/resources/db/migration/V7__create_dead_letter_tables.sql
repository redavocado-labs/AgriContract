-- java-eventing: dead letters of the service's own queues (data-governance design 8b.1, #258). Additive.
-- Copied from backend/shared/java-eventing/src/main/resources/db/eventing/V2. Times are UTC.

-- One row per message taken from a <queue>.dlq, written before the message is acked. The same event failing again
-- after a replay reopens its row (failure_count + 1). A message without a readable eventId (event_id NULL) can only
-- be parked. Rows are never deleted by the service.
CREATE TABLE dead_letter (
    dead_letter_id       CHAR(36)     NOT NULL,
    queue                VARCHAR(255) NOT NULL, -- the consumer queue, without .dlq
    original_routing_key VARCHAR(255) NOT NULL,
    event_id             CHAR(36)     NULL,
    event_type           VARCHAR(255) NULL,
    correlation_id       VARCHAR(255) NULL,
    occurred_at          VARCHAR(64)  NULL,     -- as written in the envelope
    body                 LONGBLOB     NOT NULL, -- the message, byte for byte
    properties           JSON         NOT NULL, -- its AMQP properties and headers
    status               VARCHAR(20)  NOT NULL, -- OPEN, PROPOSED, REPLAYED, PARKED
    failure_count        INT          NOT NULL,
    first_failed_at      DATETIME(3)  NOT NULL,
    last_failed_at       DATETIME(3)  NOT NULL,
    proposed_by          CHAR(36)     NULL,     -- only while PROPOSED
    proposed_at          DATETIME(3)  NULL,
    PRIMARY KEY (dead_letter_id),
    UNIQUE KEY uk_dead_letter_queue_event (queue, event_id),
    INDEX idx_dead_letter_status_failed (status, last_failed_at),
    INDEX idx_dead_letter_failed (last_failed_at)
);

-- Append-only trail: who did what, when, on which eventId. actor_id NULL: the service itself.
CREATE TABLE dead_letter_action (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    dead_letter_id  CHAR(36)     NOT NULL,
    -- PROPOSED, APPROVED (sent), REFUSED, REPLAYED (sent, no approval needed), PARKED,
    -- CANCELLED (the proposer was locked), FAILED_AGAIN
    action          VARCHAR(20)  NOT NULL,
    event_id        CHAR(36)     NULL,
    actor_id        CHAR(36)     NULL,
    actor_role      VARCHAR(20)  NULL,
    reason          VARCHAR(500) NULL,
    idempotency_key CHAR(36)     NULL,
    created_at      DATETIME(3)  NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_dead_letter_action_key (dead_letter_id, idempotency_key),
    CONSTRAINT fk_dead_letter_action_letter FOREIGN KEY (dead_letter_id) REFERENCES dead_letter (dead_letter_id)
);

-- Dedupe of user.staff_account_changed, read by the shared staff lock listener (java-eventing V1). The ledger commands
-- still deduplicate on ledger_entry.
CREATE TABLE processed_event (
    consumer_name VARCHAR(100) NOT NULL,
    event_id      CHAR(36)     NOT NULL,
    event_type    VARCHAR(100) NOT NULL,
    processed_at  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (consumer_name, event_id)
);
