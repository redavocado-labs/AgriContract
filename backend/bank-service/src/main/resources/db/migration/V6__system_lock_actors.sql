-- #912: the lock history ADMIN reads names who locked and unlocked and why. system_lock kept neither the verifier nor
-- the unlock reason. Earlier rows take them from their own bank.security_lock_changed event, whose correlationId is
-- the request nonce and which was written in the same transaction. Additive.
ALTER TABLE system_lock
    ADD COLUMN locked_by_org   VARCHAR(255) NULL,
    ADD COLUMN unlock_reason   MEDIUMTEXT   NULL,
    ADD COLUMN unlocked_by_org VARCHAR(255) NULL;

UPDATE system_lock l
    JOIN event_outbox e ON e.event_type = 'bank.security_lock_changed'
        AND e.envelope ->> '$.correlationId' = l.lock_nonce
SET l.locked_by_org = e.envelope ->> '$.payload.verifierOrgId';

UPDATE system_lock l
    JOIN event_outbox e ON e.event_type = 'bank.security_lock_changed'
        AND e.envelope ->> '$.correlationId' = l.unlock_nonce
SET l.unlocked_by_org = e.envelope ->> '$.payload.verifierOrgId',
    l.unlock_reason   = e.envelope ->> '$.payload.reason';
