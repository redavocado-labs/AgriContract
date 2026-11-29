-- #243, D128: mutual replacement. A replacement draft is an ordinary contract row pointing at the ACTIVE contract it
-- replaces; the old one points at its replacement from REPLACEMENT_PENDING on. One proposal row per draft: it lapses
-- at expires_at (3 Vietnam business days), is confirmed by the other party, and is closed when the draft is
-- withdrawn, expires or commits. Each party makes at most 3 per contract (expired ones count). All additive.
ALTER TABLE contracts
    ADD COLUMN replaces_contract_id      VARCHAR(255) NULL,
    ADD COLUMN superseded_by_contract_id VARCHAR(255) NULL,
    ADD INDEX idx_contracts_replaces (replaces_contract_id);

CREATE TABLE contract_replacement_proposal (
    replacement_contract_id VARCHAR(255) NOT NULL PRIMARY KEY,
    contract_id             VARCHAR(255) NOT NULL,
    proposed_by             VARCHAR(10)  NOT NULL,
    proposed_at             TIMESTAMP(6) NOT NULL,
    expires_at              TIMESTAMP(6) NOT NULL,
    proposal_number         TINYINT      NOT NULL,
    confirmed_at            TIMESTAMP(6) NULL,
    closed_at               TIMESTAMP(6) NULL,
    CONSTRAINT fk_replacement_proposal_contract FOREIGN KEY (contract_id) REFERENCES contracts (contract_id),
    CONSTRAINT fk_replacement_proposal_draft FOREIGN KEY (replacement_contract_id) REFERENCES contracts (contract_id),
    CONSTRAINT uk_replacement_proposal_number UNIQUE (contract_id, proposed_by, proposal_number),
    CONSTRAINT chk_replacement_proposal_number CHECK (proposal_number BETWEEN 1 AND 3),
    CONSTRAINT chk_replacement_proposal_expiry CHECK (expires_at > proposed_at),
    INDEX idx_replacement_proposal_contract (contract_id),
    INDEX idx_replacement_proposal_open (closed_at, expires_at)
);
