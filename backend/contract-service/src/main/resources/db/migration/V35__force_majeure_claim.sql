-- #244, D127: force majeure claims. A claim is a breach_case with reason FORCE_MAJEURE (same id); this table keeps what
-- the seller stated and where the decision stands. The milestone keeps the business days the reviews paused its
-- delivery deadline for and, after an approved partial claim, what the seller still owes.
ALTER TABLE milestone
    ADD COLUMN force_majeure_delay_business_days INT           NOT NULL DEFAULT 0,
    ADD COLUMN force_majeure_committed_quantity  DECIMAL(10,3) NULL;

-- A claim may be filed on a CREATED milestone whose funding is still outstanding (golden-flow-api.yaml
-- MilestoneResponse.status), and an approved total loss ends such a milestone with nothing paid or refunded.
ALTER TABLE milestone DROP CHECK chk_milestone_obligation;
ALTER TABLE milestone ADD CONSTRAINT chk_milestone_obligation CHECK (
    status IN ('CREATED', 'FORCE_MAJEURE_PENDING_REVIEW') OR funding_status = 'LOCKED'
    OR (status = 'SETTLED' AND seller_amount = 0 AND buyer_refund_amount = 0));

CREATE TABLE force_majeure_claim (
    force_majeure_claim_id  VARCHAR(36)   NOT NULL,
    contract_id             VARCHAR(255)  NOT NULL,
    milestone_id            VARCHAR(36)   NOT NULL,
    milestone_index         INT           NOT NULL,
    claim_number            INT           NOT NULL,
    event_known_on          DATE          NOT NULL,
    report_deadline         DATE          NOT NULL,
    late                    BOOLEAN       NOT NULL,
    late_reason             VARCHAR(1000) NULL,
    remaining_quantity_kg   DECIMAL(10,3) NOT NULL,
    committed_quantity      DECIMAL(10,3) NOT NULL,
    previous_status         VARCHAR(32)   NOT NULL,
    held_breach_case_id     VARCHAR(36)   NULL,
    claimed_at              TIMESTAMP(6)  NOT NULL,
    decision                VARCHAR(16)   NULL,
    final_at                TIMESTAMP(6)  NULL,
    applied_at              TIMESTAMP(6)  NULL,
    PRIMARY KEY (force_majeure_claim_id),
    CONSTRAINT uk_force_majeure_claim_number UNIQUE (milestone_id, claim_number),
    CONSTRAINT fk_force_majeure_claim_case FOREIGN KEY (force_majeure_claim_id) REFERENCES breach_case (breach_case_id) ON DELETE CASCADE,
    CONSTRAINT fk_force_majeure_claim_milestone FOREIGN KEY (milestone_id) REFERENCES milestone (milestone_id),
    CONSTRAINT chk_force_majeure_claim_number CHECK (claim_number IN (1, 2)),
    CONSTRAINT chk_force_majeure_remaining CHECK (remaining_quantity_kg >= 0 AND remaining_quantity_kg <= committed_quantity)
);
CREATE INDEX idx_force_majeure_claim_held ON force_majeure_claim (held_breach_case_id);
CREATE INDEX idx_force_majeure_claim_pending ON force_majeure_claim (final_at, applied_at);

-- Every ARBITRATOR decision with the RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR consent it was made under. Append-only.
CREATE TABLE force_majeure_decision (
    decision_id             VARCHAR(36)  NOT NULL,
    force_majeure_claim_id  VARCHAR(36)  NOT NULL,
    decision_number         INT          NOT NULL,
    decision                VARCHAR(16)  NOT NULL,
    arbitrator_id           VARCHAR(255) NOT NULL,
    statement_code          VARCHAR(64)  NOT NULL,
    statement_version       VARCHAR(16)  NOT NULL,
    statement_hash          CHAR(64)     CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    presented_content_hash  CHAR(64)     CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    decided_at              TIMESTAMP(6) NOT NULL,
    PRIMARY KEY (decision_id),
    CONSTRAINT uk_force_majeure_decision_number UNIQUE (force_majeure_claim_id, decision_number),
    CONSTRAINT fk_force_majeure_decision_claim FOREIGN KEY (force_majeure_claim_id)
        REFERENCES force_majeure_claim (force_majeure_claim_id) ON DELETE CASCADE
);

CREATE TRIGGER trg_force_majeure_decision_no_update BEFORE UPDATE ON force_majeure_decision
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'force_majeure_decision is append-only';

CREATE TRIGGER trg_force_majeure_decision_no_delete BEFORE DELETE ON force_majeure_decision
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'force_majeure_decision is append-only';
