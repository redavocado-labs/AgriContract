-- Listing suspension by an OPERATOR (D158, #901 suspendListing / unsuspendListing). Additive only.
--
-- A flag beside the status, which it never changes: unsuspend gives the listing back exactly as it was. Each suspend
-- and unsuspend is kept, append-only, with its actor, reason, time and the Idempotency-Key the OPERATOR sent.
ALTER TABLE listings
    ADD COLUMN suspended_at     DATETIME(6)  NULL,
    ADD COLUMN suspended_reason VARCHAR(500) NULL,
    ADD COLUMN suspended_by     VARCHAR(255) NULL;

CREATE TABLE listing_moderation_events
(
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    listing_id      VARCHAR(255) NOT NULL,
    action          VARCHAR(20)  NOT NULL,
    actor_id        VARCHAR(255) NOT NULL,
    reason          VARCHAR(500) NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    occurred_at     DATETIME(6)  NOT NULL,

    PRIMARY KEY (id),
    CONSTRAINT uk_listing_moderation_actor_key UNIQUE (actor_id, idempotency_key),
    CONSTRAINT fk_listing_moderation_listing FOREIGN KEY (listing_id) REFERENCES listings (listing_id),
    CONSTRAINT chk_listing_moderation_action CHECK (action IN ('SUSPEND', 'UNSUSPEND')),
    INDEX idx_listing_moderation_listing (listing_id, occurred_at)
);
