ALTER TABLE governance_action_request
    ADD COLUMN decision_note VARCHAR(1000) NULL,
    ADD COLUMN pending_lock_entry_id CHAR(36) GENERATED ALWAYS AS
        (CASE WHEN status = 'PROPOSED' THEN lock_entry_id ELSE NULL END) STORED,
    ADD COLUMN pending_pair_key VARCHAR(73) GENERATED ALWAYS AS
        (CASE WHEN status = 'PROPOSED' AND action_type = 'CLEAR_ELEVATED_RISK'
            THEN CONCAT(buyer_id, ':', seller_id) ELSE NULL END) STORED,
    ADD CONSTRAINT chk_governance_note CHECK
        ((status = 'PROPOSED' AND decision_note IS NULL)
        OR (status <> 'PROPOSED' AND decision_note IS NOT NULL AND CHAR_LENGTH(TRIM(decision_note)) > 0)),
    ADD UNIQUE KEY uk_governance_pending_lock (pending_lock_entry_id),
    ADD UNIQUE KEY uk_governance_pending_pair (pending_pair_key);
