-- archiveProduct and listMyProducts (#747). Additive only. V26 belongs to #1086.
--
-- archived_at NULL = in use. There is no unarchive: an edit keeps it. Listings of an archived product stay as they are.
ALTER TABLE products
    ADD COLUMN archived_at DATETIME(6) NULL,
    ADD INDEX idx_products_seller_organization (seller_organization_id),
    ADD INDEX idx_products_created_by (created_by);

-- openListingCount
ALTER TABLE listings
    ADD INDEX idx_listings_product_status (product_id, status);
