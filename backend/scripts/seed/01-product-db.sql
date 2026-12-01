SET NAMES utf8mb4;
-- ==============================================================
-- SEED: product_db — the single approved coffee category (Phase 2 scope is coffee only, one category per commodity).
-- The frozen contract types categoryId as uuid (#428). Products, plots and listings are created through the API by
-- demo/seed/seed-demo-data.mjs (run by demo/reset.sh), so the plot geo check and the listing/plot links run for real.
-- ==============================================================

INSERT INTO categories (category_id, name, normalized_name, status, commodity, proposed_by, proposed_by_email, created_at, updated_at)
VALUES ('5b0c1a4e-7d2f-4c61-9a3b-0e8f2d6c1a02', 'Cà phê', 'ca phe', 'APPROVED', 'COFFEE',
        '1a5a2ddd-56b9-492a-b966-99f436e0fc85', 'seller1@test.com', NOW(), NOW())
ON DUPLICATE KEY UPDATE name = VALUES(name), status = 'APPROVED', commodity = 'COFFEE', updated_at = NOW();
