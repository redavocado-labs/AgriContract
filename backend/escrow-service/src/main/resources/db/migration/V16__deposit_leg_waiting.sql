-- #528, D68: since when a deposit leg waits for the bank (REQUESTED, CANCEL_PENDING, RETURN_REQUESTED), and when the
-- operator was told it is stuck. updated_at is no measure: a cancel during the wait moves it. A leg already waiting
-- counts from its last change. Additive.
ALTER TABLE deposit_leg
    ADD COLUMN waiting_since    TIMESTAMP(6) NULL,
    ADD COLUMN stuck_alerted_at TIMESTAMP(6) NULL;

UPDATE deposit_leg
SET waiting_since = updated_at, updated_at = updated_at
WHERE status IN ('REQUESTED', 'CANCEL_PENDING', 'RETURN_REQUESTED');

ALTER TABLE deposit_leg
    ADD CONSTRAINT chk_deposit_leg_waiting CHECK (
        (status IN ('REQUESTED', 'CANCEL_PENDING', 'RETURN_REQUESTED')) = (waiting_since IS NOT NULL)),
    ADD CONSTRAINT chk_deposit_leg_stuck CHECK (stuck_alerted_at IS NULL OR waiting_since IS NOT NULL),
    ADD INDEX idx_deposit_leg_waiting (waiting_since);
