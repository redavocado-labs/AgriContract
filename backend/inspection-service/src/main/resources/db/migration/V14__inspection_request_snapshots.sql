-- Follows the merged #877/#963 inspector-lock migration (V13).
-- Pending request context survives D49 waiting and every reassignment.
CREATE TABLE inspection_request_snapshot (
    contract_id CHAR(36) NOT NULL,
    milestone_id CHAR(36) NOT NULL,
    buyer_organization_id CHAR(36) NULL,
    seller_organization_id CHAR(36) NULL,
    -- Preserve signed decimal lexemes; MySQL's binary JSON can round JSON numbers to doubles.
    goods MEDIUMTEXT NULL CHECK (goods IS NULL OR JSON_VALID(goods)),
    PRIMARY KEY (contract_id, milestone_id)
);

ALTER TABLE level1_5_inspection_assignment
    ADD COLUMN buyer_organization_id CHAR(36) NULL,
    ADD COLUMN seller_organization_id CHAR(36) NULL,
    ADD COLUMN goods MEDIUMTEXT NULL CHECK (goods IS NULL OR JSON_VALID(goods));
