-- #793: the two parties of every contract escrow holds money for, from contract.signed. deposit_leg cannot tell: a
-- seller without a deposit has no leg, yet a penalty may be taken from the milestone payment it was due (D121).
CREATE TABLE escrow_contract
(
    contract_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    buyer_id    CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    seller_id   CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL, -- NULL only on a backfilled row, see below
    created_at  DATETIME(6) NOT NULL,

    PRIMARY KEY (contract_id),
    INDEX idx_escrow_contract_buyer (buyer_id),
    INDEX idx_escrow_contract_seller (seller_id)
);

-- Contracts signed before this table: the seller is whoever locked the seller deposit or was paid as the seller. A
-- contract with neither yet keeps seller_id NULL.
INSERT INTO escrow_contract (contract_id, buyer_id, seller_id, created_at)
SELECT b.contract_id,
       b.user_id,
       COALESCE(
               (SELECT s.user_id FROM deposit_leg s WHERE s.contract_id = b.contract_id AND s.leg = 'SELLER'),
               (SELECT MIN(p.user_id) FROM settlement_leg p
                WHERE p.contract_id = b.contract_id AND p.entry_type = 'RELEASE_TO_SELLER'),
               (SELECT MIN(r.user_id) FROM remedy_leg r
                WHERE r.contract_id = b.contract_id AND r.payee_role = 'SELLER')),
       b.created_at
FROM deposit_leg b
WHERE b.leg = 'BUYER';
