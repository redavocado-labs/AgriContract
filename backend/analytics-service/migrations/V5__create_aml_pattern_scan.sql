-- analytics-service — additive migration (creates new tables only), issue #271.
-- AmlPatternScanJob (analytics-service-phase2-design.md §3.5) publishes analytics.structuring_pattern_detected.
--  * event_outbox: the transactional outbox of @agricontract/eventing (same table as the other Node services).
--    The job writes the event here in the same transaction as aml_reported_pattern; only the poller publishes.
--  * aml_reported_pattern: one row per report published (one event each).
--  * aml_reported_contract: every contract already part of a report, per buyer-seller pair. D106: a cluster is
--    reported only when it holds a contract that is not here yet. The window slides every day, so a cluster that
--    only lost its oldest contracts adds no row and publishes nothing; a re-run of the same window, or a second
--    instance scanning at once (it waits on the first one's rows, then hits the primary key), publishes nothing.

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
    near_threshold_count INT         NOT NULL,
    window_start         DATETIME(3) NOT NULL,
    window_end           DATETIME(3) NOT NULL,
    event_id             CHAR(36)    NOT NULL, -- the analytics.structuring_pattern_detected envelope
    detected_at          DATETIME(3) NOT NULL,
    PRIMARY KEY (pattern_id),
    INDEX idx_aml_reported_pattern_pair (buyer_id, seller_id),
    INDEX idx_aml_reported_pattern_time (detected_at)
);

CREATE TABLE IF NOT EXISTS aml_reported_contract (
    buyer_id    CHAR(36) NOT NULL,
    seller_id   CHAR(36) NOT NULL,
    contract_id CHAR(36) NOT NULL,
    pattern_id  CHAR(36) NOT NULL, -- the first report that held the contract
    PRIMARY KEY (buyer_id, seller_id, contract_id),
    INDEX idx_aml_reported_contract_pattern (pattern_id)
);
