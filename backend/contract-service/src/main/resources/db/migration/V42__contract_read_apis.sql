-- #1052, D186: what the read APIs of one contract show and no table kept yet. Additive.

-- The words each party may add to a flag and to its answer. Outside the consent hash, never in an event.
ALTER TABLE milestone
    ADD COLUMN flag_note          VARCHAR(1000) NULL,
    ADD COLUMN flag_response_note VARCHAR(1000) NULL,
    ADD CONSTRAINT chk_milestone_flag_notes CHECK (flag_issue_type IS NOT NULL
        OR (flag_note IS NULL AND flag_response_note IS NULL));

-- Type and size of an evidence file as it was uploaded. NULL for files uploaded before this migration.
ALTER TABLE milestone_evidence_file
    ADD COLUMN content_type VARCHAR(50) NULL,
    ADD COLUMN size_bytes   BIGINT      NULL,
    ADD CONSTRAINT chk_milestone_evidence_metadata CHECK ((content_type IS NULL) = (size_bytes IS NULL)
        AND (size_bytes IS NULL OR size_bytes > 0)),
    ADD INDEX idx_milestone_evidence_contract (contract_id, uploaded_at);

-- One row per terms change while negotiating: the canonical terms before and after. Revisions made before this table
-- are not reconstructed.
CREATE TABLE contract_terms_revision (
    revision_id     CHAR(36)     CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    contract_id     VARCHAR(255) NOT NULL,
    terms_version   INT          NOT NULL, -- the version this revision made
    revised_by      VARCHAR(8)   NOT NULL,
    revised_at      TIMESTAMP(6) NOT NULL,
    previous_terms  LONGTEXT     NOT NULL,
    revised_terms   LONGTEXT     NOT NULL,
    PRIMARY KEY (revision_id),
    CONSTRAINT uk_contract_terms_revision_version UNIQUE (contract_id, terms_version),
    CONSTRAINT fk_contract_terms_revision_contract FOREIGN KEY (contract_id) REFERENCES contracts (contract_id),
    CONSTRAINT chk_contract_terms_revision_role CHECK (revised_by IN ('BUYER', 'SELLER'))
);

CREATE TRIGGER trg_contract_terms_revision_no_update BEFORE UPDATE ON contract_terms_revision
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'contract_terms_revision is append-only';

CREATE TRIGGER trg_contract_terms_revision_no_delete BEFORE DELETE ON contract_terms_revision
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'contract_terms_revision is append-only';

-- The timeline moments whose time no other table keeps: how an offer or a contract ended, and every failed batch lock.
CREATE TABLE contract_moment (
    moment_id        BIGINT         NOT NULL AUTO_INCREMENT,
    contract_id      VARCHAR(255)   NOT NULL,
    moment_type      VARCHAR(32)    NOT NULL,
    actor            VARCHAR(16)    NOT NULL,
    milestone_index  INT            NULL,
    amount           DECIMAL(19, 2) NULL,
    occurred_at      TIMESTAMP(6)   NOT NULL,
    PRIMARY KEY (moment_id),
    INDEX idx_contract_moment_contract (contract_id, occurred_at),
    CONSTRAINT fk_contract_moment_contract FOREIGN KEY (contract_id) REFERENCES contracts (contract_id),
    CONSTRAINT chk_contract_moment_type CHECK (moment_type IN ('WITHDRAWN', 'TERMINATED', 'SUPERSEDED',
        'FUNDING_FAILED')),
    CONSTRAINT chk_contract_moment_actor CHECK (actor IN ('BUYER', 'SELLER', 'SYSTEM'))
);

CREATE TRIGGER trg_contract_moment_no_update BEFORE UPDATE ON contract_moment
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'contract_moment is append-only';

CREATE TRIGGER trg_contract_moment_no_delete BEFORE DELETE ON contract_moment
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'contract_moment is append-only';

-- Who read whose contact details, on which contract. Ids only, never the phone or the address.
CREATE TABLE contact_access_log (
    access_id        BIGINT       NOT NULL AUTO_INCREMENT,
    contract_id      VARCHAR(255) NOT NULL,
    reader_user_id   VARCHAR(255) NOT NULL,
    subject_user_id  VARCHAR(255) NOT NULL,
    read_at          TIMESTAMP(6) NOT NULL,
    PRIMARY KEY (access_id),
    INDEX idx_contact_access_log_contract (contract_id, read_at),
    CONSTRAINT fk_contact_access_log_contract FOREIGN KEY (contract_id) REFERENCES contracts (contract_id)
);

CREATE TRIGGER trg_contact_access_log_no_update BEFORE UPDATE ON contact_access_log
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'contact_access_log is append-only';

CREATE TRIGGER trg_contact_access_log_no_delete BEFORE DELETE ON contact_access_log
    FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'contact_access_log is append-only';
