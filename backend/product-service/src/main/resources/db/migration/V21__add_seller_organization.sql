-- A listing belongs to the seller's organization (D132, issue #836). Additive only; V17-V20 are taken by open PRs.
--
-- seller_organization_id and seller_org_name are copied from user-service getOrganizationMembershipInternal when the
-- listing is created and never change after. NULL on a legacy row, or when the seller is in no organization yet.
-- proposed_by_org_name is copied the same way when a category is proposed.
ALTER TABLE listings
    ADD COLUMN seller_organization_id VARCHAR(36) NULL,
    ADD COLUMN seller_org_name VARCHAR(255) NULL;

CREATE INDEX idx_listings_seller_organization_status ON listings (seller_organization_id, status);

ALTER TABLE categories
    ADD COLUMN proposed_by_org_name VARCHAR(255) NULL;
