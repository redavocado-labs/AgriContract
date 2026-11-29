-- #242, D105: why a contract is ending, stored with the contract-level remedy decision that moves its money (the
-- decision row itself has no breach case: V28 keeps breach cases on milestone decisions). One termination per contract
-- and per decision. contract.terminated is built from this row once escrow clears the lock (D93). All additive.
CREATE TABLE contract_termination (
    remedy_decision_id      VARCHAR(36)  NOT NULL PRIMARY KEY,
    contract_id             VARCHAR(255) NOT NULL,
    termination_type        VARCHAR(40)  NOT NULL,
    requested_by            VARCHAR(10)  NOT NULL,
    attribution_decision_id VARCHAR(36)  NULL,
    breach_case_id          VARCHAR(36)  NULL,
    affected_milestone_ids  JSON         NOT NULL,
    created_at              TIMESTAMP(6) NOT NULL,
    CONSTRAINT uk_contract_termination_contract UNIQUE (contract_id),
    CONSTRAINT fk_contract_termination_decision FOREIGN KEY (remedy_decision_id)
        REFERENCES remedy_decision (remedy_decision_id),
    CONSTRAINT chk_contract_termination_attribution CHECK (
        (termination_type = 'TERMINATION_FOR_BREACH') = (attribution_decision_id IS NOT NULL)
        AND (breach_case_id IS NULL OR attribution_decision_id IS NOT NULL))
);
