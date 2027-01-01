-- Applied by provision-runtime.sh as a provisioning administrator after Flyway.
-- No global/schema grants or inherited roles may be attached to this account.
-- The ledger is append-only: no UPDATE or DELETE, ever.
GRANT SELECT, INSERT ON bank_db.ledger_entry TO 'bank_runtime'@'%';
-- Suspicious transaction reports are append-only too.
GRANT SELECT, INSERT ON bank_db.suspicious_transaction_report TO 'bank_runtime'@'%';
-- The outbox poller marks rows PUBLISHED and records failed attempts; nothing ever deletes them.
GRANT SELECT, INSERT, UPDATE ON bank_db.event_outbox TO 'bank_runtime'@'%';
-- Verifier keys and nonces are append-only. Only release fields can change in the lock history.
GRANT SELECT, INSERT ON bank_db.verifier_public_key TO 'bank_runtime'@'%';
GRANT SELECT, INSERT ON bank_db.verifier_nonce TO 'bank_runtime'@'%';
GRANT SELECT, INSERT, UPDATE (status, released_at, unlock_nonce, unlock_reason, unlocked_by_org)
    ON bank_db.system_lock TO 'bank_runtime'@'%';
-- D122 demo switch: set on and off by the demo operator (upsert), never deleted.
GRANT SELECT, INSERT, UPDATE ON bank_db.demo_insufficient_funds TO 'bank_runtime'@'%';
-- Dead letters (#258): the status of a letter changes; its trail is append-only.
GRANT SELECT, INSERT, UPDATE ON bank_db.dead_letter TO 'bank_runtime'@'%';
GRANT SELECT, INSERT ON bank_db.dead_letter_action TO 'bank_runtime'@'%';
GRANT SELECT, INSERT ON bank_db.processed_event TO 'bank_runtime'@'%';
