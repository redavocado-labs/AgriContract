CREATE TABLE pair_risk_state (
    buyer_id CHAR(36) NOT NULL,
    seller_id CHAR(36) NOT NULL,
    status VARCHAR(20) NOT NULL,
    first_detected_at DATETIME(6) NOT NULL,
    last_detected_at DATETIME(6) NOT NULL,
    review_due_at DATETIME(6) NOT NULL,
    contract_count INT NOT NULL,
    PRIMARY KEY (buyer_id, seller_id),
    CONSTRAINT chk_pair_risk_status CHECK (status IN ('NORMAL', 'ELEVATED_RISK')),
    CONSTRAINT chk_pair_risk_count CHECK (contract_count > 0),
    INDEX idx_pair_risk_expiry (status, review_due_at, buyer_id, seller_id),
    INDEX idx_pair_risk_listing (status, last_detected_at DESC, buyer_id, seller_id)
);

CREATE TABLE pair_risk_detection_receipt (
    event_id CHAR(36) PRIMARY KEY,
    buyer_id CHAR(36) NOT NULL,
    seller_id CHAR(36) NOT NULL,
    detected_at DATETIME(6) NOT NULL
);
