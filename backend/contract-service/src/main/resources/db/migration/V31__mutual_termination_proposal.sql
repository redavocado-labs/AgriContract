-- #242, D105: mutual termination proposals. A proposal lapses at expires_at (3 Vietnam business days) unless the
-- other party confirms it; each party makes at most 3 per contract (expired ones count). Insert once, then only
-- confirmed_at is set. The contract row lock orders proposals of one contract. All additive.
CREATE TABLE mutual_termination_proposal (
    proposal_id     VARCHAR(36)  NOT NULL PRIMARY KEY,
    contract_id     VARCHAR(255) NOT NULL,
    proposed_by     VARCHAR(10)  NOT NULL,
    proposed_at     TIMESTAMP(6) NOT NULL,
    expires_at      TIMESTAMP(6) NOT NULL,
    proposal_number TINYINT      NOT NULL,
    confirmed_at    TIMESTAMP(6) NULL,
    CONSTRAINT fk_mutual_termination_proposal_contract FOREIGN KEY (contract_id) REFERENCES contracts (contract_id),
    CONSTRAINT uk_mutual_termination_proposal_number UNIQUE (contract_id, proposed_by, proposal_number),
    CONSTRAINT chk_mutual_termination_proposal_number CHECK (proposal_number BETWEEN 1 AND 3),
    CONSTRAINT chk_mutual_termination_proposal_expiry CHECK (expires_at > proposed_at),
    INDEX idx_mutual_termination_proposal_contract (contract_id)
);
