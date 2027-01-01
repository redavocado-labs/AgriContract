-- #847 (D132): risk records of a buyer and a seller organization belong to the organization pair.
-- Additive: the check only widens, no row changes.
ALTER TABLE audit_record DROP CHECK chk_audit_record_subject_type;
ALTER TABLE audit_record
    ADD CONSTRAINT chk_audit_record_subject_type
        CHECK (subject_type IN ('CONTRACT', 'USER_PAIR', 'SYSTEM', 'USER', 'ORGANIZATION_PAIR'));
