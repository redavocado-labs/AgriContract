-- #854, D139: an offer not signed by both parties is withdrawn by the system at offer_expires_at (end of the Nth
-- Vietnam business day after its creation or last terms change, N = offer_validity_business_days, 1 to 5).
-- Offers already open get 7 days from this migration, so none expires the moment it runs. A replacement draft keeps
-- the expiry of its own proposal (D128) and a contract past the offer stage has none. All additive.
ALTER TABLE contracts
    ADD COLUMN offer_validity_business_days TINYINT      NOT NULL DEFAULT 5,
    ADD COLUMN offer_expires_at             TIMESTAMP(6) NULL,
    ADD CONSTRAINT chk_contracts_offer_validity CHECK (offer_validity_business_days BETWEEN 1 AND 5),
    ADD INDEX idx_contracts_offer_expiry (status, offer_expires_at);

UPDATE contracts
SET offer_expires_at = CURRENT_TIMESTAMP(6) + INTERVAL 7 DAY
WHERE status IN ('OFFERED', 'NEGOTIATING')
  AND replaces_contract_id IS NULL
  AND terms_snapshot IS NOT NULL;
