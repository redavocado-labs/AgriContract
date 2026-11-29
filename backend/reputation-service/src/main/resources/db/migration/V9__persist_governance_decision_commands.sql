-- Append-only receipts. Pre-existing terminal actions have no replay identity and still conflict.
CREATE TABLE governance_decision_command (
    command_id CHAR(36) PRIMARY KEY,
    action_id CHAR(36) NOT NULL,
    status VARCHAR(15) NOT NULL,
    actor_id CHAR(36) NOT NULL,
    note VARCHAR(1000) NOT NULL,
    CONSTRAINT uk_governance_decision_action UNIQUE (action_id),
    CONSTRAINT fk_governance_decision_action FOREIGN KEY (action_id) REFERENCES governance_action_request(request_id),
    CONSTRAINT chk_governance_command_status CHECK (status IN ('APPROVED', 'REJECTED')),
    CONSTRAINT chk_governance_command_note CHECK (CHAR_LENGTH(TRIM(note)) > 0)
);
