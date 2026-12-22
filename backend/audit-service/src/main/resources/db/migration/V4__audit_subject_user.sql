-- #972 (D116, D141): staff account changes and reputation UNLOCK_EARLY governance steps belong to one user.
-- Additive: the check only widens, no row changes.
ALTER TABLE audit_record DROP CHECK chk_audit_record_subject_type;
ALTER TABLE audit_record
    ADD CONSTRAINT chk_audit_record_subject_type CHECK (subject_type IN ('CONTRACT', 'USER_PAIR', 'SYSTEM', 'USER'));
