-- Every product has an owner (#913, D132, D169). Additive only.
--
-- seller_organization_id is copied from user-service getOrganizationMembershipInternal when the product is created and
-- never changes after; NULL while the seller is in no organization, whose own account (created_by) then owns it.
-- Rows from before this migration keep both NULL: no backfill, and nobody may change them.
ALTER TABLE products
    ADD COLUMN seller_organization_id VARCHAR(36) NULL,
    ADD COLUMN created_by VARCHAR(255) NULL;

-- updateProduct Idempotency-Keys, unique per seller account. Written in the edit's transaction, so a key exists exactly
-- when its edit committed; request_fingerprint tells a replay from a reuse with another body.
CREATE TABLE product_edit_keys
(
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    seller_id           VARCHAR(255) NOT NULL,
    idempotency_key     VARCHAR(255) NOT NULL,
    product_id          VARCHAR(255) NOT NULL,
    request_fingerprint CHAR(64)     NOT NULL,
    created_at          DATETIME(6)  NOT NULL,

    PRIMARY KEY (id),
    CONSTRAINT uk_product_edit_keys_seller_key UNIQUE (seller_id, idempotency_key),
    CONSTRAINT fk_product_edit_keys_product FOREIGN KEY (product_id) REFERENCES products (product_id)
);
