-- #872, D164: settlement_path takes the frozen MilestoneSettlementView.path values. The old DISPUTE_RESOLVED did not
-- record which way a dispute ended, so it cannot be split on existing rows: they become INSPECTION_RESOLVED, the old
-- INSPECTED_CONFORMING too. Only local dev data has such rows; the demo database is rebuilt by demo/reset.sh.
ALTER TABLE milestone DROP CHECK chk_milestone_settlement;

UPDATE milestone SET settlement_path = 'INSPECTION_RESOLVED'
WHERE settlement_path IN ('DISPUTE_RESOLVED', 'INSPECTED_CONFORMING');

ALTER TABLE milestone
    ADD CONSTRAINT chk_milestone_settlement CHECK (
        (settlement_path IS NULL) = (billable_quantity_kg IS NULL)
        AND (settlement_path IS NULL) = (seller_amount IS NULL)
        AND (settlement_path IS NULL) = (buyer_refund_amount IS NULL)
        AND (settlement_path IS NULL) = (settled_at IS NULL)
        AND (settlement_path IS NULL OR settlement_path IN ('CLEAN_CONFIRMED', 'CLEAN_AUTO_CONFIRMED',
             'SELLER_SILENT_QUANTITY', 'INSPECTION_RESOLVED', 'CONCEDED', 'MUTUAL_SETTLEMENT', 'FORCE_MAJEURE',
             'BREACH_DECISION'))
        AND (seller_amount IS NULL OR (seller_amount >= 0 AND buyer_refund_amount >= 0
             AND seller_amount + buyer_refund_amount = batch_amount)));
