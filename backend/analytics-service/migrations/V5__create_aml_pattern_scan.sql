-- analytics-service — additive migration (creates new tables only), issue #271.
-- AmlPatternScanJob (analytics-service-phase2-design.md §3.5) publishes analytics.structuring_pattern_detected.
--  * event_outbox: the transactional outbox of @agricontract/eventing (same table as the other Node services).
--    The job writes the event here in the same transaction as aml_reported_pattern; only the poller publishes.
--  * aml_reported_pattern: one row per pattern already reported. A pattern is a buyer-seller pair plus the exact
--    set of its near-threshold contracts in the scan window (pattern_key = SHA-256 of the sorted contract ids).
--    The UNIQUE key makes a re-run of the same window, or two instances scanning at once, a no-op; a cluster
--    that gained a contract has a new key and is reported again.

CREATE TABLE IF NOT EXISTS event_outbox (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    event_id     CHAR(36)      NOT NULL,
    event_type   VARCHAR(100)  NOT NULL,
    aggregate_id VARCHAR(255)  NOT NULL,
    envelope     JSON          NOT NULL,
    status       VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    attempts     INT           NOT NULL DEFAULT 0,
    last_error   VARCHAR(1000) NULL,
    created_at   DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    published_at DATETIME(3)   NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_event_outbox_event_id (event_id),
    INDEX idx_event_outbox_status_id (status, id)
);

CREATE TABLE IF NOT EXISTS aml_reported_pattern (
    pattern_id           CHAR(36)    NOT NULL,
    buyer_id             CHAR(36)    NOT NULL,
    seller_id            CHAR(36)    NOT NULL,
    pattern_key          CHAR(64)    NOT NULL, -- SHA-256 hex of the sorted contract ids
    near_threshold_count INT         NOT NULL,
    window_start         DATETIME(3) NOT NULL,
    window_end           DATETIME(3) NOT NULL,
    event_id             CHAR(36)    NOT NULL, -- the analytics.structuring_pattern_detected envelope
    detected_at          DATETIME(3) NOT NULL,
    PRIMARY KEY (pattern_id),
    UNIQUE KEY uq_aml_reported_pattern (buyer_id, seller_id, pattern_key),
    INDEX idx_aml_reported_pattern_time (detected_at)
);
