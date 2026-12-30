SET NAMES utf8mb4;
-- ==============================================================
-- SEED: user_db — one profile per account of the realm import (infra/keycloak/agricontract-realm.json).
-- Phase 2 scope: Robusta/Arabica coffee from Dak Lak / Lam Dong, buyer is an exporter in TP.HCM.
-- Services read the contact email from verified_email (#344, #647), so every profile has it set.
-- Staff accounts need a profile too, otherwise the web client sends them to /onboarding.
-- ==============================================================

INSERT INTO user_profiles (user_id, organization_name, role, email, phone, address, verification_status, verified_email, email_verified_at, created_at, updated_at)
VALUES
  ('1de004cd-8493-463c-8f32-6c7b75bcbf16', 'Công ty TNHH Xuất khẩu Cà phê Tây Nguyên', 'BUYER',
   'buyer1@test.com', '0283 775 2468', '58 Nguyễn Thị Thập, P. Tân Phú, Quận 7, TP. Hồ Chí Minh',
   'VERIFIED', 'buyer1@test.com', NOW(6), NOW(), NOW()),
  ('1a5a2ddd-56b9-492a-b966-99f436e0fc85', 'HTX Nông nghiệp Dịch vụ Cà phê Ea Tu', 'SELLER',
   'seller1@test.com', '0262 386 1357', 'Thôn 4, xã Ea Tu, TP. Buôn Ma Thuột, Đắk Lắk',
   'VERIFIED', 'seller1@test.com', NOW(6), NOW(), NOW()),
  ('5ab029bc-847d-4d1b-aa67-935c6200d459', 'Hộ kinh doanh Cà phê Cư M''gar', 'SELLER',
   'seller2@test.com', '0935 214 806', 'Buôn Ea Mdroh, xã Quảng Hiệp, huyện Cư M''gar, Đắk Lắk',
   'VERIFIED', 'seller2@test.com', NOW(6), NOW(), NOW()),
  ('64a24041-1596-4474-b972-3b016f1a194d', 'Công ty CP Giám định Cà phê và Hàng hóa Đắk Lắk', 'INSPECTOR',
   'inspector1@test.com', '0262 395 0123', '12 Lê Duẩn, P. Tân Thành, TP. Buôn Ma Thuột, Đắk Lắk',
   'VERIFIED', 'inspector1@test.com', NOW(6), NOW(), NOW()),
  ('33eeb16a-f9e0-43ad-97fb-b350b1dfa942', 'Ban Vận hành AgriContract', 'OPERATOR',
   'operator1@test.com', '0283 911 0001', 'Tầng 5, 25 Nguyễn Văn Linh, Quận 7, TP. Hồ Chí Minh',
   'VERIFIED', 'operator1@test.com', NOW(6), NOW(), NOW()),
  ('42e7c3b5-3648-4b9d-829a-33bf68f7a555', 'Ban Trọng tài AgriContract', 'ARBITRATOR',
   'arbitrator1@test.com', '0283 911 0002', 'Tầng 5, 25 Nguyễn Văn Linh, Quận 7, TP. Hồ Chí Minh',
   'VERIFIED', 'arbitrator1@test.com', NOW(6), NOW(), NOW()),
  ('b7d2e4a1-3c5f-4e8a-9b61-2f4d8c7a1e52', 'Công ty TNHH Kiểm định Nông sản Buôn Ma Thuột', 'INSPECTOR',
   'inspector2@test.com', '0262 395 0456', '86 Phan Bội Châu, P. Thành Công, TP. Buôn Ma Thuột, Đắk Lắk',
   'VERIFIED', 'inspector2@test.com', NOW(6), NOW(), NOW()),
  ('c3e8f1b2-7a4d-4c9e-8f25-6b1a9d3e7c48', 'Ban Vận hành AgriContract', 'OPERATOR',
   'operator2@test.com', '0283 911 0004', 'Tầng 5, 25 Nguyễn Văn Linh, Quận 7, TP. Hồ Chí Minh',
   'VERIFIED', 'operator2@test.com', NOW(6), NOW(), NOW()),
  ('d9a4c6e3-2b8f-4a1d-9e73-5c2f8b4d1a96', 'Ban Trọng tài AgriContract', 'ARBITRATOR',
   'arbitrator2@test.com', '0283 911 0005', 'Tầng 5, 25 Nguyễn Văn Linh, Quận 7, TP. Hồ Chí Minh',
   'VERIFIED', 'arbitrator2@test.com', NOW(6), NOW(), NOW()),
  ('0e66c774-e2dd-42fb-9d4c-d8e4a2d20250', 'Quản trị hệ thống AgriContract', 'ADMIN',
   'admin1@test.com', '0283 911 0003', 'Tầng 5, 25 Nguyễn Văn Linh, Quận 7, TP. Hồ Chí Minh',
   'VERIFIED', 'admin1@test.com', NOW(6), NOW(), NOW()),
  -- D141 (design §13): a second ADMIN, so every staff account change mails another ADMIN in the demo.
  ('e5b3a7d2-8c1f-4e6a-b94d-3a7c2e5f8d10', 'Quản trị hệ thống AgriContract', 'ADMIN',
   'admin2@test.com', '0283 911 0006', 'Tầng 5, 25 Nguyễn Văn Linh, Quận 7, TP. Hồ Chí Minh',
   'VERIFIED', 'admin2@test.com', NOW(6), NOW(), NOW())
ON DUPLICATE KEY UPDATE
  organization_name = VALUES(organization_name), phone = VALUES(phone), address = VALUES(address),
  verification_status = 'VERIFIED', verified_email = VALUES(verified_email),
  email_verified_at = COALESCE(email_verified_at, VALUES(email_verified_at)), updated_at = NOW();

-- D141 (design §13): an INSPECTOR is assignable only once OPERATOR has recorded the licence. The seeded inspectors count
-- as recorded with their current expiry (V14 backfills databases seeded before it).
UPDATE user_profiles
SET inspector_licence_recorded_at = COALESCE(inspector_licence_recorded_at, NOW(6))
WHERE user_id IN ('64a24041-1596-4474-b972-3b016f1a194d', 'b7d2e4a1-3c5f-4e8a-9b61-2f4d8c7a1e52');

-- D132 (design §10): one VERIFIED organization per trading account, whose account is its legal representative and so
-- holds TRADE, SIGN and ADMINISTER with no end. The ids are fixed: other services' seeds and tests may use them.
-- The tax codes are made up on purpose (they start with 0000), so they never name a real company.
-- An organization or membership that already exists is left as it is.
INSERT INTO organization (organization_id, tax_code, type, trading_role, legal_name, address, status, legal_representative_name, legal_representative_user_id, created_at, verified_at)
VALUES
  ('a1000000-0000-4000-8000-000000000001', '0000000101', 'ENTERPRISE', 'BUYER',
   'Công ty TNHH Xuất khẩu Cà phê Tây Nguyên', '58 Nguyễn Thị Thập, P. Tân Phú, Quận 7, TP. Hồ Chí Minh',
   'VERIFIED', 'Nguyễn Minh Quân', '1de004cd-8493-463c-8f32-6c7b75bcbf16', NOW(6), NOW(6)),
  ('a1000000-0000-4000-8000-000000000002', '0000000102', 'ENTERPRISE', 'SELLER',
   'HTX Nông nghiệp Dịch vụ Cà phê Ea Tu', 'Thôn 4, xã Ea Tu, TP. Buôn Ma Thuột, Đắk Lắk',
   'VERIFIED', 'Y Thắng Niê', '1a5a2ddd-56b9-492a-b966-99f436e0fc85', NOW(6), NOW(6)),
  ('a1000000-0000-4000-8000-000000000003', '0000000103', 'HOUSEHOLD', 'SELLER',
   'Hộ kinh doanh Cà phê Cư M''gar', 'Buôn Ea Mdroh, xã Quảng Hiệp, huyện Cư M''gar, Đắk Lắk',
   'VERIFIED', 'H''Lan Mlô', '5ab029bc-847d-4d1b-aa67-935c6200d459', NOW(6), NOW(6))
ON DUPLICATE KEY UPDATE organization_id = organization.organization_id;

INSERT INTO organization_membership (user_id, organization_id, legal_representative, can_trade, can_sign, can_administer, status, joined_at)
VALUES
  ('1de004cd-8493-463c-8f32-6c7b75bcbf16', 'a1000000-0000-4000-8000-000000000001', TRUE, TRUE, TRUE, TRUE, 'ACTIVE', NOW(6)),
  ('1a5a2ddd-56b9-492a-b966-99f436e0fc85', 'a1000000-0000-4000-8000-000000000002', TRUE, TRUE, TRUE, TRUE, 'ACTIVE', NOW(6)),
  ('5ab029bc-847d-4d1b-aa67-935c6200d459', 'a1000000-0000-4000-8000-000000000003', TRUE, TRUE, TRUE, TRUE, 'ACTIVE', NOW(6))
ON DUPLICATE KEY UPDATE user_id = organization_membership.user_id;
