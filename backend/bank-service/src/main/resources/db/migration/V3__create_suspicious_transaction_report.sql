CREATE TABLE suspicious_transaction_report (
    report_id            CHAR(36)     NOT NULL,
    source_event_id      CHAR(36)     NOT NULL,
    buyer_id             CHAR(36)     NOT NULL,
    seller_id            CHAR(36)     NOT NULL,
    contract_ids         JSON         NOT NULL,
    near_threshold_count BIGINT      NOT NULL,
    window_start         DATETIME(6)  NOT NULL,
    window_end           DATETIME(6)  NOT NULL,
    detected_at          DATETIME(6)  NOT NULL,
    report_hash          CHAR(64)     NOT NULL,
    created_at           DATETIME(6)  NOT NULL,
    PRIMARY KEY (report_id),
    CONSTRAINT uk_str_source_event UNIQUE (source_event_id),
    CONSTRAINT uk_str_pair_window_end UNIQUE (buyer_id, seller_id, window_end)
);
