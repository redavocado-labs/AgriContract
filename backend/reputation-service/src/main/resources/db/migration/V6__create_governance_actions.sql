CREATE TABLE governance_action_request (
    request_id CHAR(36) PRIMARY KEY,
    action_type VARCHAR(30) NOT NULL,
    lock_entry_id CHAR(36) NULL,
    target_user_id CHAR(36) NULL,
    buyer_id CHAR(36) NULL,
    seller_id CHAR(36) NULL,
    status VARCHAR(15) NOT NULL,
    reason TEXT NOT NULL,
    proposed_by CHAR(36) NOT NULL,
    proposed_role VARCHAR(20) NOT NULL,
    proposed_at DATETIME(6) NOT NULL,
    decided_by CHAR(36) NULL,
    decided_role VARCHAR(20) NULL,
    decided_at DATETIME(6) NULL,
    CONSTRAINT fk_governance_lock FOREIGN KEY (lock_entry_id) REFERENCES lock_entry(entry_id),
    CONSTRAINT chk_governance_type CHECK (action_type IN ('UNLOCK_EARLY', 'CLEAR_ELEVATED_RISK')),
    CONSTRAINT chk_governance_status CHECK (status IN ('PROPOSED', 'APPROVED', 'REJECTED')),
    CONSTRAINT chk_governance_actors CHECK (decided_by IS NULL OR decided_by <> proposed_by),
    CONSTRAINT chk_governance_roles CHECK (proposed_role = 'OPERATOR'
        AND (decided_role IS NULL OR decided_role = 'ARBITRATOR')),
    CONSTRAINT chk_governance_decision CHECK ((status = 'PROPOSED' AND decided_by IS NULL AND decided_role IS NULL AND decided_at IS NULL)
        OR (status <> 'PROPOSED' AND decided_by IS NOT NULL AND decided_role IS NOT NULL
            AND decided_role = 'ARBITRATOR' AND decided_at IS NOT NULL)),
    CONSTRAINT chk_governance_target CHECK ((action_type = 'UNLOCK_EARLY'
        AND lock_entry_id IS NOT NULL AND target_user_id IS NOT NULL
        AND buyer_id IS NULL AND seller_id IS NULL)
        OR (action_type = 'CLEAR_ELEVATED_RISK' AND lock_entry_id IS NULL AND target_user_id IS NULL
            AND buyer_id IS NOT NULL AND seller_id IS NOT NULL AND buyer_id <> seller_id)),
    INDEX idx_governance_lock (lock_entry_id, status)
);

ALTER TABLE lock_override_event ADD CONSTRAINT uk_override_lock_entry UNIQUE (lock_entry_id);
