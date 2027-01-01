---
name: api-gateway-phase2-design
description: "API Gateway Phase 2 — route/access matrix cho 12 services, JWT/header trust boundary, internal endpoint isolation và edge failure policy."
status: DESIGNED — chưa code.
metadata:
  type: design
  phase: 2
  extends: "api-gateway Phase 1; AgriContract Architecture v2 §1/§8/§9"
  related: "user-service-phase2-design.md §4; file-service-phase2-design.md §6; bank-service-phase2-design.md §3.5"
---

## 1. Bối cảnh & Scope

Phase 1 Gateway route 5 service và `SecurityConfig` đang `permitAll`; filter tự quyết định hai public prefix rồi inject identity headers. Phase 2 có 12 business services, thêm public reference APIs, Admin/Inspector workflows, internal-only APIs và External Verifier security endpoints. Nếu chỉ thêm route mà không chốt access matrix, endpoint nội bộ hoặc dữ liệu PII rất dễ bị expose.

Gateway chịu trách nhiệm:

- Validate JWT và phân loại route coarse-grained.
- Strip mọi identity header từ client rồi inject identity đã xác thực.
- Route tới đúng service, áp timeout/request-size/rate policy ở edge.
- Chặn `/internal/**` và service ports khỏi external traffic.

Gateway **không** chịu trách nhiệm ownership, KYC, reputation lock, contract state, file business access hoặc quyết định tiền.

## 2. Authentication & Header Trust Boundary

```text
Client → Nginx → API Gateway (verify JWT/JWKS) → downstream service
```

Với authenticated request, Gateway xoá các header client có thể giả mạo rồi inject lại:

| Header | Nguồn |
|---|---|
| `X-User-Id` | JWT `sub` |
| `X-User-Role` | Keycloak `realm_access.roles`, chỉ giữ role ứng dụng |
| `X-User-Auth-Time` | JWT `auth_time` (epoch giây) — lần nhập mật khẩu gần nhất, cho step-up ký hợp đồng (signature §6 bước 2). Token không có claim (vd password grant) thì không gửi header; service cần step-up phải từ chối (**thêm 08/11/2026, #356**) |
| `X-Correlation-Id` | Giữ UUID hợp lệ từ client hoặc sinh mới |
| `X-Gateway-Secret` | Secret deployment, không nhận giá trị client |

Gateway xoá `Authorization` trước khi chuyển xuống service theo pattern Phase 1; downstream tin headers chỉ khi gateway secret hợp lệ. **Sửa 17/07/2026 — bỏ inject `X-User-Email`:** giảm PII rải qua header/log của mọi hop, và email trong JWT claim có thể lệch với `contactInfo` ở `user_profiles`; service cần email người dùng luôn lấy qua `GET /internal/v1/users/{userId}` (user-service §4.3), không tin bất kỳ header nào. Gateway chỉ strip `Authorization` + `X-User-*` + internal secret — header `X-Api-Key` của route audit-hash public đi qua nguyên vẹn. Service-to-service dùng network nội bộ + `SERVICE_INTERNAL_SECRET`, tiến hoá mTLS.

### 2.1 Websocket: vé dùng 1 lần (22/12/2026, D160)

Browser không gắn được header `Authorization` khi mở websocket, và token Keycloak không bao giờ được nằm trên URL (lộ qua log thì dùng được mọi API tới khi hết hạn). Luồng:

1. FE gọi `POST /api/v1/ws-tickets` bằng Bearer như mọi request. Gateway tự trả `{ticket, expiresAt}` — không xuống service nào. Vé ngẫu nhiên, lưu trong bộ nhớ gateway (1 instance) kèm `X-User-Id`, `X-User-Role`.
2. FE mở `/ws/v1/notifications?ticket=…` hoặc `/ws/v1/conversations?ticket=…` trong 30 giây.
3. Gateway đổi vé lấy danh tính, **xoá vé** (dùng 1 lần), bỏ query `ticket`, gắn `X-User-*` + `X-Gateway-Secret` như HTTP rồi chuyển xuống. Vé thiếu / lạ / đã dùng / hết hạn → `401`.

Vé chỉ mở websocket: route HTTP không bao giờ nhận vé. Socket mở rồi sống tới khi đóng; rớt thì FE xin vé mới. conversation-service và notification-service không đổi gì. Cùng kiểu Slack `rtm.connect` (URL có vé, 30 giây). Gateway restart → vé chưa dùng mất, FE xin lại.

### 2.2 Staff bị khoá: denylist (22/12/2026, D162)

Khoá staff (user-service §13) cắt phiên Keycloak, nhưng access token đã cấp còn hợp lệ tới khi hết hạn (≤ 5 phút, `accessTokenLifespan`). Để không hở 5 phút đó: khi khoá, user-service ghi `locked-user:<userId>` vào Redis, TTL 5 phút; mở khoá thì xoá key. Gateway kiểm key ở **mọi** request có token (kể cả `POST /api/v1/ws-tickets`); có → `401`, không chuyển xuống service. Lý do làm ở gateway: một chỗ bịt cho mọi service, không mỗi service tự nhớ danh sách khoá.

Redis lỗi → gateway **cho qua** (fail-open), log `DENYLIST_UNAVAILABLE` + health check đỏ. Không chặn hết route staff khi Redis chết: hệ thống không được sống chết theo Redis, và phải trùng 2 sự cố (staff bị khoá + Redis chết trong đúng 5 phút đó) mới lọt — xem §8.

Public request không được inject identity giả. Nếu JWT optional nhưng hợp lệ, Gateway có thể inject context; JWT sai/expired luôn trả `401`, không hạ xuống anonymous.

## 3. Route & Access Matrix

### 3.1 Public — không cần JWT

| Path | Destination | Policy |
|---|---|---|
| `GET /api/v1/listings/**` | product-service | Public read only |
| `GET /api/v1/products/**` | product-service | Chỉ endpoint catalog/listing-public được permit; `/products/mine` không match rule public cụ thể |
| `GET /api/v1/prices/**` | pricing-service | Reference data |
| `GET /api/v1/product-images/{imageId}` | product-service | **Bổ sung 02/12/2026:** ảnh sản phẩm đã quét xong (`getProductImage`, #830), cache được |
| `GET /api/v1/security/audit-hash` | audit-service | `X-Api-Key` + rate limit; hash read-only. **Sửa 17/07/2026:** data (`audit_record`) thuộc audit-service nên audit-service serve trực tiếp — bank-service chỉ giữ lock/unlock (bank §3.5.1), không tạo Feign bank→audit chỉ để đọc hộ |
| `GET /api/v1/consents/statements/{code}` | user-service | **Mới 02/12/2026:** câu chữ consent đang hiệu lực, gồm điều khoản sử dụng — đọc được trước khi đăng nhập |
| `POST /api/v1/public/organizations/representative-requests` | user-service | **Mới 02/12/2026 (D132):** người đại diện theo pháp luật chưa có tài khoản gửi công văn thu hồi/từ chối ủy quyền; rate limit per-IP, OPERATOR xác minh thủ công |
| `GET /api/v1/public/document-signing-certificate` | audit-service | **Mới 03/12/2026 (D141):** chứng thư ký PDF của sàn + dấu vân tay cho trang "Kiểm tra chữ ký tài liệu" (hash-chain §4.7); cache được |
| `POST /api/v1/public/account-recovery/**` | user-service | **Mới 03/12/2026 (D141):** khôi phục tài khoản khi không đăng nhập được — OTP qua số điện thoại, yêu cầu kèm CCCD, xác minh liên hệ mới, link "Không phải tôi" (user-service §14); rate limit per-IP ở gateway, giới hạn số mã mỗi ngày ở user-service (D183) |
| `/actuator/health`, `/actuator/info` | Gateway | Public operational probe; không expose env/config |

Public policy match theo **method + exact path pattern**, không dùng prefix rộng như Phase 1 (`startsWith("/products")`).

### 3.2 Authenticated Buyer/Seller/common

| Prefix | Destination | Ghi chú |
|---|---|---|
| `/api/v1/users/**` | user-service | `/me`, register, safe public user DTO |
| `/api/v1/products/**`, `/api/v1/listings/**`, `/api/v1/plots/**`, `POST /api/v1/product-images` | product-service | Write/owned reads authenticated. Upload ảnh sản phẩm (`uploadProductImage`, SELLER) thay cho dán link (bổ sung 02/12/2026) |
| `/api/v1/categories/**` | product-service | **Bổ sung 12/10/2026** (thiếu trong matrix, phát hiện ở PR #150): đọc danh mục + `POST` đề xuất category mới (BUYER/SELLER, role check ở service). Duyệt/từ chối category **không** nằm ở prefix này — canonical là `/api/v1/admin/categories/**` (OPERATOR, bảng dưới). Hai path Phase 1 `PUT /api/v1/categories/{id}/approve\|reject` (`ADMIN`) đã bỏ (#424): duyệt/từ chối chỉ còn ở `/api/v1/admin/categories/{id}/approve\|reject`, OPERATOR, path cũ trả 404. |
| `/api/v1/contracts/**`, `/api/v1/milestones/**` | contract-service | Ownership/state ở contract-service |
| `/api/v1/escrows/**` | escrow-service | Chỉ participant-owned read/commands đã expose |
| `/api/v1/inspections/**` | inspection-service | Role/assignment ở service |
| `/api/v1/reputation/**` | reputation-service | Gồm `public-summary` (**đổi 17/07/2026:** authenticated, không còn public no-auth — mọi bên cần xem uy tín đối tác đều đã login; hạ exposure scraping lock-history); credit export cần consent/authorization ở service |
| `/api/v1/rfqs/**` | rfq-service | **Mới 02/12/2026 (D130):** RFQ của tổ chức buyer; role + quyền giao dịch kiểm ở service |
| `/api/v1/conversations/**` | conversation-service | **Mới 02/12/2026 (D131):** chat theo RFQ/hợp đồng; thành viên tổ chức kiểm ở service |
| `POST /api/v1/ws-tickets` | gateway tự trả, không xuống service | **Mới 22/12/2026 (D160):** vé dùng 1 lần để mở websocket — xem §2.1 |
| `GET /ws/v1/conversations?ticket=` (WebSocket upgrade) | conversation-service | **Mới 02/12/2026:** chỉ đẩy tin xuống; **sửa 22/12/2026 (D160):** xác thực bằng vé lúc bắt tay (§2.1), gateway gắn `X-User-*` như HTTP; không gửi lệnh qua websocket |
| `/api/v1/organizations/**`, `/api/v1/consents/**` | user-service | **Mới 02/12/2026 (D132, D136):** tổ chức, thành viên, lời mời, ủy quyền; sổ consent của chính người gọi |
| `/api/v1/eudr/**` | audit-service | **Mới 02/12/2026 (D135):** gói bằng chứng EUDR của hợp đồng mình; service kiểm người gọi thuộc tổ chức bên hợp đồng |
| `/api/v1/notifications/**` | notification-service | **Mới 04/12/2026 (D147):** thông báo trong app của chính người gọi + preferences email (notification design §11.4) |
| `GET /ws/v1/notifications?ticket=` (WebSocket upgrade) | notification-service | **Mới 04/12/2026 (D147):** chỉ đẩy xuống, như `/ws/v1/conversations`: vé kiểm lúc bắt tay (§2.1, D160), gateway gắn `X-User-*`; client không gửi gì lên (notification design §11.5) |

~~`/api/v1/notifications/**` bị loại khỏi matrix (17/07/2026) — notification-service không có end-user API trong Phase 2.~~ **Đưa lại vào matrix 04/12/2026 (D147)**, xem 2 dòng ở bảng trên. `/internal/v1/notifications/**` (OTP email/SMS) vẫn không route.

### 3.3 Role-gated

| Path | Role tại Gateway | Destination |
|---|---|---|
| `GET /api/v1/admin/users?verificationStatus=...`, `GET /api/v1/admin/users/{id}` (chi tiết KYC có read-audit, #155), `POST /api/v1/admin/users/{id}/verify\|reject` | OPERATOR | user-service (KYC) |
| `PUT /api/v1/admin/staff/{id}/inspector-licence` (exact path, đứng trước wildcard dưới) | OPERATOR | user-service — **mới 03/12/2026 (D141):** nhập / rút ngắn hạn giấy phép INSPECTOR |
| `/api/v1/admin/staff/**` | ADMIN | user-service — **mới 03/12/2026 (D141):** tạo / khoá / mở khoá nhân viên, role cố định (user-service §13) |
| `/api/v1/admin/account-recovery/**` | OPERATOR | user-service — **mới 03/12/2026 (D141):** xem giấy tờ và duyệt yêu cầu khôi phục mất cả email lẫn số điện thoại; tải file (`/requests/*/documents/*`) dùng timeout dài như các đường tải file khác |
| `/api/v1/admin/users/**` còn lại | ADMIN | user-service — **03/12/2026 (D141):** bỏ API đổi role |
| `GET /api/v1/admin/accounts` | ADMIN, OPERATOR, ARBITRATOR | user-service — **mới 22/12/2026:** `searchAccounts` (contract `x-roles`), tra tài khoản theo tên tổ chức, không trả liên hệ; ngoại lệ có chủ đích của luật một role mỗi path vì chỉ đọc |
| `/api/v1/admin/categories/**`, `/api/v1/admin/products/**` | OPERATOR | product-service |
| ~~Route `InitiateLevel2Inspection`~~ | — | **Bỏ (D114):** Level 2 chỉ mở khi bên bị quy lỗi chọn lúc phản đối kết quả 1.5, không còn thao tác của ARBITRATOR |
| `POST\|DELETE /api/v1/inspections/level2-organisations/**` | ADMIN | inspection-service — **D115:** allowlist tổ chức Level 2 (đọc danh sách: authenticated) |
| `/api/v1/admin/inspections/**` còn lại (case ID, review `PENDING_REVIEW`, upload thủ công) | OPERATOR | inspection-service |
| `POST /api/v1/admin/reputation/actions/propose` | OPERATOR | reputation-service |
| `POST /api/v1/admin/reputation/actions/{id}/approve\|reject` | ARBITRATOR | reputation-service |
| `/api/v1/admin/reputation/**` còn lại (đọc hàng đợi) | OPERATOR, ARBITRATOR | reputation-service |
| `POST /api/v1/contracts/{id}/breach-cases/{id}/review\|resolve`, `POST .../milestones/{id}/force-majeure/resolve` | ARBITRATOR | contract-service |
| `/api/v1/contracts/{id}/activation/cancel/**`, `POST /api/v1/contracts/{id}/activation/cancel` (exact, đứng trước dòng dưới) | BUYER, SELLER | contract-service — **D42:** bên của hợp đồng yêu cầu huỷ khi khoá cọc thất bại |
| `POST /api/v1/contracts/{id}/activation/**` còn lại, retry funding milestone | OPERATOR | contract-service |
| `/api/v1/admin/prices/**` hoặc `POST /api/v1/prices/manual` | OPERATOR | pricing-service |
| `/api/v1/admin/analytics/**`, `/api/v1/analytics/**` | ADMIN | analytics-service |
| `/api/v1/admin/security/**` | ADMIN | bank-service — đọc lịch sử `system_lock`/`used_nonce`, admin security workflow; **không** được emergency unlock |
| `/api/v1/admin/audit/**` | ADMIN | audit-service — verify status, export bằng chứng per-contract (VIAC/toà), trigger EUDR report. **Mới 17/07/2026** — trước đây `AUDIT_SERVICE_URL` có trong config nhưng không route nào dùng tường minh. **24/11/2026 (D97):** gồm nhật ký theo hợp đồng, chuỗi toàn hệ thống và kiểm chuỗi (hash-chain §4.6) |
| `/api/v1/audit/**` | BUYER, SELLER | audit-service — nhật ký bằng chứng + kiểm chuỗi của hợp đồng mình (hash-chain §4.6, D97, 24/11/2026). Service kiểm người gọi là bên của hợp đồng; ADMIN dùng `/api/v1/admin/audit/**` |
| `POST /api/v1/admin/dlq/{service}/messages/{id}/decision` (đứng trước dòng dưới) | ADMIN | service trong path — duyệt/từ chối replay nhóm tiền/security/evidence, governance §8b.1 (30/12/2026, #258) |
| `GET /api/v1/admin/dlq/{service}/messages` | OPERATOR, ADMIN | service trong path — chỉ đọc, không trả payload |
| `/api/v1/admin/dlq/{service}/**` còn lại | OPERATOR | service trong path — replay, park |
| `/api/v1/inspector/**` | INSPECTOR | inspection-service |
| `/api/v1/admin/conversations/**` | OPERATOR, ARBITRATOR | conversation-service — **mới 02/12/2026:** chỉ đọc khi hợp đồng gắn cuộc đang có dispute, bắt buộc lý do, read-audit (conversation design §2.4); `GET /api/v1/admin/conversations?contractId=` chỉ trả metadata (03/12/2026) |
| `/api/v1/admin/files/**` | OPERATOR | file-service — **mới 03/12/2026 (#868):** đọc `email_intake_failure` (mail report Level 2 không lưu được) |
| `/api/v1/admin/organizations/**` | OPERATOR | user-service — **mới 02/12/2026 (D132):** duyệt hồ sơ tổ chức/ủy quyền (maker-checker 2 OPERATOR), tạm khoá khẩn cấp thành viên theo yêu cầu người đại diện |
| `/api/v1/admin/eudr/**` | OPERATOR | audit-service — **mới 02/12/2026 (D135):** hàng chờ gói bằng chứng sinh lỗi, sinh lại. Kết luận lớp 3 EUDR đi qua `/api/v1/admin/plot-reviews/**` (product-service, D134) |

Gateway role gate là lớp coarse-grained; service vẫn kiểm tra role + resource assignment.

**Sync SRS v1.6 (12/10/2026, thay đoạn bổ sung OPERATOR ngày 18/07):** mỗi route nhận **đúng role staff của chức năng đó** — không còn dạng `ADMIN|OPERATOR`, không có Admin fallback (`data-governance-phase2-design.md` §5.4). OPERATOR: KYC, moderate, giá manual, intake/review inspection, retry activation/funding, propose reputation/replay. ARBITRATOR: breach case, force majeure, khởi tạo Level 2, approve/reject reputation. ADMIN: account/role, audit, security, analytics, approve replay. Route `/api/v1/contracts/**` cho Buyer/Seller vẫn là authenticated wildcard; các route ARBITRATOR/OPERATOR trong contract-service là exact path đứng trước wildcard đó (rule §6). Service vẫn re-check role — Gateway chỉ là lớp ngoài.

### 3.4 External Verifier

| Path | Authentication | Destination |
|---|---|---|
| `POST /api/v1/security/emergency-lock` | Asymmetric signature, timestamp + nonce/replay guard | bank-service |
| `POST /api/v1/security/emergency-unlock` | Mirror asymmetric verification; không Admin bypass | bank-service |

Hai endpoint này không dùng JWT user flow và không bị filter ép `X-User-*`. Gateway preserve raw signed body, áp request cap **64 KB**, không retry, và cộng rate bucket per-IP nhỏ (đề xuất 10 req/phút — **mới 17/07/2026**: verify chữ ký bất đối xứng tốn CPU, chặn flood chữ ký rác ngay tại edge; verification thật vẫn ở bank-service). Verification mật mã cuối cùng nằm ở bank-service. Contract wire dùng ES256 và body `keyId` + `signedPayload` + `signature` theo `bank-service §3.5.2`.

### 3.5 Internal-only — không có external route

- `/internal/v1/users/**`
- `/internal/v1/notifications/**`
- File-service raw upload/download/attach APIs dành cho owning service.
- Bank ledger command/read APIs/events (gồm đường escrow-service đọc ledger cho statement export — bank §5b.2).
- `/internal/v1/rfqs/**`, `/internal/v1/listings/match-candidates`, `/internal/v1/organizations/**`, `/internal/v1/consents/**` (mới 02/12/2026).
- `/internal/v1/audit/**` (read API cho `LedgerAuditReconciliationJob` — hash-chain §4.5, mới 18/07/2026).
- Service reconciliation, outbox poller và webhook nội bộ không được liệt kê public.

Request external có path `/internal/**` trả `404` hoặc `403` ngay tại Gateway; không forward.

## 4. Authorization Ownership

| Concern | Owner |
|---|---|
| JWT validity, coarse role, public/private route | Gateway |
| User ownership/PII | user-service |
| KYC/authorization expiry | user-service + caller use-case |
| Listing/contract participant ownership | product/contract-service |
| Reputation lock | user projection + caller use-case; không Gateway |
| File access | Service sở hữu `fileId`, proxy bytes từ file-service |
| Emergency signature/replay | bank-service |

Không gọi user-service từ `UserContextInjectionFilter`; tránh biến mọi request thành dependency đồng bộ và tránh cascading failure.

## 5. Edge Policies

### 5.1 Timeout & retry

- GET idempotent: timeout rõ ràng; chỉ retry khi route cho phép và lỗi kết nối xảy ra trước response.
- POST/PUT/PATCH/DELETE: Gateway không tự retry nếu không có idempotency key được service định nghĩa.
- Upload/download dùng timeout riêng, không dùng timeout ngắn của JSON API.
- Circuit breaker ở Gateway chỉ bảo vệ tài nguyên/fast-fail; fallback không được giả response nghiệp vụ thành công.

### 5.2 Request size

- JSON API default cap nhỏ (đề xuất 1 MB).
- Direct upload cap 10 MB và email intake 20 MB được file-service enforce streaming theo owner design; Gateway chỉ cho upload qua business endpoint đã uỷ quyền, không expose raw file-service. **Làm rõ (17/07/2026, đóng mâu thuẫn với file-service §3):** business service nhận multipart từ end-user rồi gọi entrypoint nội bộ uỷ quyền `StoreOnBehalfOf` của file-service — entrypoint này giữ nguyên semantics `DIRECT_UPLOAD` (virus-scan, cap 10 MB, whitelist contentType), **không phải** `store()`/`SYSTEM_GENERATED` vốn bỏ qua scan. Xem file-service §3 (cập nhật cùng ngày).
- Emergency lock/unlock cap nhỏ (đề xuất 64 KB) để giữ signature verification deterministic.

### 5.3 Rate limit

- Nginx giữ coarse per-IP rate limit.
- Gateway áp route bucket per-IP cho verifier lock/unlock (10/phút), audit-hash (60/phút) và các route public/auth cần chống flood; trả 429 kèm `Retry-After`, không forward request bị chặn. **Chốt 02/11/2026 (#320):** counter giữ trong memory của gateway, không dùng Redis — Phase 2 chạy 1 instance gateway nên limit chính xác, và edge không phụ thuộc Redis (`RedisRateLimiter` fail-open khi Redis lỗi, tức route kill-switch mất limit mà không có tín hiệu). Khi chạy nhiều replica gateway phải chuyển sang store dùng chung (limit thực tế thành N × limit, counter reset khi restart). IP lấy từ socket peer; chỉ đọc `X-Forwarded-For` khi `gateway.rate-limit.trusted-proxies` > 0, để client không tự chọn bucket.
- OTP resend/attempt business limits nằm ở contract-service theo `signature-phase2-design.md`; Gateway chỉ chống flood thô, không thay counter nghiệp vụ.

### 5.4 CORS & observability

- CORS allowlist từ config deployment, không wildcard kèm credential.
- Mọi response có correlation ID; log path template, status, latency và destination, không log Authorization/OTP/email body.
- Chỉ expose `health/info`; metrics cần network/admin protection.

## 6. Configuration Delta

`application.yml` thêm route URI/env cho:

```text
BANK_SERVICE_URL
INSPECTION_SERVICE_URL
REPUTATION_SERVICE_URL
FILE_SERVICE_URL (internal route only, normally no external predicate)
PRICING_SERVICE_URL
AUDIT_SERVICE_URL
ANALYTICS_SERVICE_URL
```

Route definitions phải có order rõ: exact public/role routes trước wildcard authenticated routes; `/internal/**` deny trước tất cả.

`SecurityConfig` chuyển từ `anyExchange().permitAll()` sang explicit public permit + authenticated default. Role-specific path dùng Keycloak application roles, bỏ qua các realm management roles không thuộc enum ứng dụng.

## 7. Failure & Security Cases

- JWT thiếu/sai/expired trên protected route → `401`.
- Token của staff vừa bị khoá (key denylist còn) → `401` (§2.2).
- Vé websocket thiếu/lạ/đã dùng/hết hạn → `401`; vé gửi lên route HTTP → bị bỏ qua như không có token (§2.1).
- JWT hợp lệ nhưng thiếu role yêu cầu → `403`.
- Client tự gửi `X-User-Id`, `X-User-Role`, internal secret → bị strip/overwrite.
- Unknown/unrouted path → `404`, không fallback tới service gần nhất.
- Downstream timeout → `504/503` với correlation ID; không fabricate success.
- Gateway không có emergency unlock path cho Admin; chữ ký External Verifier là đường duy nhất.

## 8. Known Limitations / Out of Scope

- Internal secret trong shared network yếu hơn mTLS; mTLS là production evolution.
- Gateway không phải WAF; Nginx/Cloudflare là lớp DDoS/bot nâng cấp.
- Route matrix cần cập nhật khi endpoint implementation cuối cùng đổi tên; test route contract bắt buộc ngăn drift.
- Centralized fine-grained authorization bị loại có chủ đích; domain service giữ ownership/state logic.
- **Denylist staff (D162):** Redis chết trong 5 phút sau khi khoá một staff thì token cũ của người đó còn dùng được tới khi hết hạn. Chấp nhận: gateway fail-open có báo động; production có thể thêm cache cục bộ của danh sách khoá.
- **Kho vé websocket trong bộ nhớ (D160):** chạy nhiều replica gateway phải chuyển sang kho dùng chung.

## 9. Status — API Gateway Design

**Chốt:** Gateway là edge authentication/routing boundary, không phải business authorization service. Public match theo method + exact pattern; authenticated default; internal APIs không route. Identity headers luôn strip rồi inject. External Verifier lock/unlock giữ đường auth riêng, không Admin bypass và không automatic retry.

**Cập nhật 17/07/2026 (rà soát cross-service):** `audit-hash` route về audit-service (chủ data); `public-summary` chuyển authenticated; bỏ route `/api/v1/notifications/**` (API không tồn tại); bỏ inject `X-User-Email` (email lấy qua internal API); thêm `/api/v1/admin/audit/**`; rate bucket cho emergency lock/unlock; upload uỷ quyền qua `StoreOnBehalfOf` của file-service — giữ nguyên virus-scan.

---

*Design bổ sung: 16/07/2026 · Sync role SRS v1.6: 12/10/2026 ·  Rà soát cross-service + sửa: 17/07/2026 · Chưa code · Sẵn sàng đồng bộ vào SDS/Architecture ở lần regenerate kế tiếp.*
