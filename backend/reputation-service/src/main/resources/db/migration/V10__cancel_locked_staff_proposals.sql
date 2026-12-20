ALTER TABLE governance_action_request
    DROP CHECK chk_governance_status,
    DROP CHECK chk_governance_decision,
    ADD CONSTRAINT chk_governance_status CHECK (status IN ('PROPOSED', 'APPROVED', 'REJECTED', 'CANCELLED')),
    ADD CONSTRAINT chk_governance_decision CHECK (
        (status = 'PROPOSED' AND decided_by IS NULL AND decided_role IS NULL AND decided_at IS NULL)
        OR (status IN ('APPROVED', 'REJECTED') AND decided_by IS NOT NULL AND decided_role IS NOT NULL AND decided_role = 'ARBITRATOR' AND decided_at IS NOT NULL)
        OR (status = 'CANCELLED' AND decided_by IS NULL AND decided_role IS NULL AND decided_at IS NOT NULL)),
    ADD INDEX idx_governance_proposer_status (proposed_by, status, request_id);

CREATE TABLE governance_staff_event_receipt (event_id CHAR(36) PRIMARY KEY);
CREATE TABLE governance_proposer_mutex (user_id CHAR(36) PRIMARY KEY);
