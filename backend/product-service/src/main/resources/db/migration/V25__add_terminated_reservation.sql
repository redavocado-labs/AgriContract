-- contract.terminated (#820, design 8b.2): a COMMITTED reservation ends as TERMINATED and keeps the quantity that went
-- back to the listing. What still counts against the listing is reserved_quantity - returned_quantity. Additive.
ALTER TABLE listing_reservations
    ADD COLUMN returned_quantity DECIMAL(15, 3) NOT NULL DEFAULT 0 AFTER reserved_quantity,
    DROP CHECK chk_listing_reservations_status,
    ADD CONSTRAINT chk_listing_reservations_status
        CHECK (status IN ('RESERVED', 'SIGNED_RELEASABLE', 'COMMITTED', 'RELEASED', 'TERMINATED')),
    ADD CONSTRAINT chk_listing_reservations_returned_quantity
        CHECK (returned_quantity >= 0 AND returned_quantity <= reserved_quantity);
