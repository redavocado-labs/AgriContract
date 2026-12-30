CREATE TABLE dead_letter (
    dead_letter_id CHAR(36) NOT NULL PRIMARY KEY,
    queue VARCHAR(200) NOT NULL,
    original_routing_key VARCHAR(255) NOT NULL,
    event_id CHAR(36) NULL,
    event_type LONGTEXT NULL,
    correlation_id LONGTEXT NULL,
    occurred_at VARCHAR(40) NULL,
    body LONGBLOB NOT NULL,
    headers LONGBLOB NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'OPEN',
    failure_count INT NOT NULL DEFAULT 1,
    first_failed_at DATETIME(6) NOT NULL,
    last_failed_at DATETIME(6) NOT NULL,
    proposed_by CHAR(36) NULL,
    proposed_at DATETIME(6) NULL,
    last_reason VARCHAR(500) NULL,
    UNIQUE KEY uk_dead_letter_queue_event (queue, event_id),
    INDEX idx_dead_letter_status_failed (status, last_failed_at),
    INDEX idx_dead_letter_proposer (proposed_by, status),
    CONSTRAINT chk_dead_letter_status CHECK (status IN ('OPEN', 'PROPOSED', 'REPLAYED', 'PARKED')),
    CONSTRAINT chk_dead_letter_failures CHECK (failure_count >= 1)
);

CREATE TABLE dead_letter_action (
    action_id CHAR(36) NOT NULL PRIMARY KEY,
    dead_letter_id CHAR(36) NOT NULL,
    action_type VARCHAR(32) NOT NULL,
    actor_id CHAR(36) NULL,
    actor_role VARCHAR(32) NOT NULL,
    event_id CHAR(36) NULL,
    reason VARCHAR(500) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    INDEX idx_dead_letter_action_letter (dead_letter_id, created_at),
    CONSTRAINT fk_dead_letter_action_letter FOREIGN KEY (dead_letter_id) REFERENCES dead_letter(dead_letter_id)
);
