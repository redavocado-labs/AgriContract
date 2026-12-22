-- #993: optimistic lock on categories, so two OPERATORs deciding the same PENDING category at once cannot both
-- commit (and send the proposer both category.approved and category.rejected). Existing and seeded rows start at 0.
-- V17 to V19 are taken by #950 (feat/901-category-reads), still open.
ALTER TABLE categories ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
