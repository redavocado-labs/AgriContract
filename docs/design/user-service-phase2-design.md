---
name: user-service-phase2-design
description: "User-service Phase 2 — profile tổ chức, KYC/thẩm quyền đại diện, cache trạng thái khoá và tách public/internal DTO."
status: DESIGNED — chưa code.
metadata:
  type: design
  phase: 2
  extends: "user-service Phase 1; AgriContract Architecture v2 §3.1; SDS Phần 5 §2"
  related: "signature-phase2-design.md §5; reputation-service-phase2-design.md §6; file-service-phase2-design.md §6"
---

## 1. Bối cảnh & Scope

Phase 1 có `UserProfile` tối giản (`organizationName`, `role`, contact info, `verificationStatus`) và ba API đăng ký/đọc profile. Phase 2 giữ `user-service` là cầu nối profile với Keycloak, đồng thời bổ sung hai trách nhiệm đã được các design khác yêu cầu nhưng chưa có owner document:

1. Xác minh pháp nhân và thẩm quyền đại diện của Buyer/Seller trước khi họ tham gia giao dịch có ràng buộc.
2. Enforce trạng thái khoá do `reputation-service` quyết định, không tự tính điểm hay thời hạn khoá.

`user-service` **không** lưu password/token, không ký hợp đồng và không sở hữu `Signature`. Keycloak sở hữu credential; `contract-service` sở hữu `Signature`, `signature_otp`, `signedContentHash` và transition `SIGNED`; `reputation-service` sở hữu lock ledger và công thức `lockDurationDays`.

## 2. Domain Model — `UserProfile`

> **Sửa 02/12/2026 (D132):** bên giao dịch chuyển sang `Organization` + `Membership` (§10). `organizationName` và `authorizationExpiresAt` theo tài khoản dưới đây là mô hình cũ, thay bằng hồ sơ tổ chức và giấy ủy quyền theo thành viên; role BUYER/SELLER của tài khoản phải trùng vai trò của tổ chức.

| Field | Loại | Ghi chú |
|---|---|---|
| `userId` | String/UUID | Keycloak `sub`, identity ổn định |
| `organizationName` | VARCHAR | Tên ghi trên giấy phép: pháp nhân, HTX, hoặc hộ kinh doanh/cá nhân (**sửa 13/11/2026, D46** — cá nhân/hộ kinh doanh cũng được đăng ký, vẫn phải upload giấy phép để KYC) |
| `role` | `BUYER \| SELLER \| ADMIN \| INSPECTOR \| OPERATOR \| ARBITRATOR` | Role nguồn từ Keycloak; Phase 1 cần mở enum cho INSPECTOR; **OPERATOR mới 18/07/2026** — vận hành hằng ngày (KYC, review, moderate, retry activation); **ARBITRATOR mới 12/10/2026** (SRS v1.6) — phán xử breach/FM, khởi tạo Level 2, approve maker-checker reputation. Matrix ở `data-governance-phase2-design.md` §5. API gán role **reject** tổ hợp `OPERATOR` + `ARBITRATOR` trên cùng account (chống tự propose rồi tự approve) |
| `contactInfo` | VO | Email, phone, address; dữ liệu riêng tư |
| `verificationStatus` | `PENDING \| VERIFIED \| REJECTED` | State KYC hiện tại |
| `authorizationExpiresAt` | TIMESTAMP nullable | Instant UTC của hạn trên giấy uỷ quyền; giấy date-only hết hạn `23:59:59.999 ICT`, `NULL` chỉ khi giấy ghi vô thời hạn (time convention: milestone-escrow §1.1) |
| `lockedUntil` | TIMESTAMP nullable | Projection/cache từ reputation events; không phải source of truth |
| `verifiedByActorId` | UUID nullable | Người thực hiện quyết định KYC gần nhất — OPERATOR (đổi tên 18/07/2026 từ `verifiedByAdminId`; từ 12/10/2026 ADMIN không duyệt KYC, giữ tên `actor` cho trung tính) |
| `verifiedAt` | TIMESTAMP nullable | Thời điểm verify |
| `rejectionReason` | TEXT nullable | Bắt buộc khi reject, xoá khi hồ sơ được nộp lại |

### 2.1 State machine KYC

```text
REGISTER → PENDING ──verify──▶ VERIFIED
                 └─reject───▶ REJECTED ──resubmit──▶ PENDING
```

- `verify()` chỉ chạy từ `PENDING`; ghi Operator, thời điểm và `authorizationExpiresAt` đúng theo giấy tờ thật.
- `reject(reason)` chỉ chạy từ `PENDING`; `reason` không được rỗng.
- `resubmit()` chạy từ `REJECTED`, đưa về `PENDING`; file hồ sơ nằm ở file-service, user-service chỉ giữ reference/metadata cần thiết khi implementation chốt form.
- `authorizationExpiresAt <= now()` làm thẩm quyền **không còn hợp lệ** nhưng không tự đổi `verificationStatus`; giữ lịch sử quyết định KYC, còn gate runtime kiểm cả hai điều kiện.

### 2.2 Lock projection

`lockedUntil` là bản sao trạng thái phục vụ enforce nhanh. `reputation-service` vẫn là nguồn quyết định duy nhất:

- `reputation.locked {eventId, userId, lockedUntil, lockRevision, occurredAt}` → apply nếu `lockRevision > last_lock_revision` (atomic, cùng UPDATE), set `lockedUntil = incoming lockedUntil` (effective lock = MAX trên các lock đang active, do reputation-service tính — D53; không MAX lại ở user-service) + `last_lock_revision = lockRevision`.
- `reputation.unlocked {eventId, userId, effectiveLockedUntil, occurredAt}` (**sửa 17/07/2026**) → set `lockedUntil = effectiveLockedUntil` (timestamp nếu user còn lock khác đang hiệu lực, `NULL` nếu hết khoá). Không tự "clear": user có thể có **nhiều lock chồng nhau** (cancel 2 hợp đồng → 2 `lock_entry`), unlock sớm 1 cái không có nghĩa hết khoá — reputation-service (source of truth, giữ toàn bộ `lock_entry`) tính lại effective lock rồi gửi kết quả; user-service chỉ set theo, không suy luận. **Ordering bằng `lockRevision` persist (sửa 18/07/2026):** reputation-service cấp revision tăng dần per user (đếm số event lock/unlock đã phát cho user đó); user_profiles lưu `last_lock_revision`, chỉ apply khi incoming lớn hơn — atomic trong cùng UPDATE. `occurredAt` giữ lại cho audit/debug nhưng KHÔNG dùng làm ordering: nó không được persist trước đây (restart xong không còn gì để so — idempotency log chỉ chặn đúng eventId đã thấy, không chặn event CŨ có eventId khác tới muộn) và timestamp dính clock skew/tie.
- Consumer lưu `eventId` vào idempotency log; RabbitMQ redelivery không được apply hai lần.
- Sau khi apply thành công, user-service publish notification command đã enrich contact info (`notification.user_lock_changed_requested`); reputation-service không cần và không được gọi ngược để lấy email.
- Reconciliation endpoint nội bộ của reputation-service là fallback vận hành, không được gọi trên mọi request nghiệp vụ.

### 2.3 Luồng đăng ký, email và tài khoản chưa xác minh (chốt 13/11/2026, D45/D46/D47)

**Luồng (D47):**

1. **Trang đăng ký Keycloak** (theme Keycloakify): email, mật khẩu, chọn **người mua / người bán**. Keycloak gắn realm role `BUYER`/`SELLER` ngay lúc tạo tài khoản, nên token đầu tiên đã có role (chọn role ở React thì phải gắn role rồi bắt user đăng nhập lại). Keycloak 24 không tự gắn realm role theo ô người dùng chọn: cần một event-listener SPI nhỏ (jar trong `/opt/keycloak/providers`) bắt sự kiện `REGISTER`, đọc thuộc tính chọn role (validator chỉ nhận `BUYER|SELLER`, thuộc tính chỉ admin sửa được sau khi tạo) và gắn role tương ứng. Không ai tự đăng ký được role staff.
2. **Tự đăng nhập, về React `/onboarding`**: tên trên giấy phép (`organizationName`, D46), số điện thoại (**xác minh bằng OTP SMS, bắt buộc trước khi nộp — D141, §14**), upload giấy phép. Ô email **điền sẵn từ token và khoá**: email đăng nhập Keycloak = email hồ sơ. Gửi form = `POST /api/v1/users/register`; user-service vẫn lấy email từ body và không so với token (gateway không chuyển email, api-gateway design §2) — gọi API thẳng với email khác chỉ tự hại mình vì vẫn phải nhập mã gửi về đó.
3. **Nhập mã OTP** gửi về email (§4.4): mã được gửi ngay khi hồ sơ được tạo; màn nhập mã hiện rõ "Mã đã gửi tới <email>" kèm nút "Sai email? Đăng xuất và đăng ký lại".
4. **Chờ Operator duyệt KYC.**

**KYC chỉ sau khi email đã xác minh (D45):** hồ sơ và giấy phép được lưu ngay lúc gửi form, nhưng hàng chờ KYC (§4.2) chỉ liệt kê hồ sơ đã xác minh email; `verify`/`reject` hồ sơ chưa xác minh email → 409. Không tách "xác minh email trước rồi mới upload" (phải tách register thành 2 lần gọi + thêm trạng thái hồ sơ thiếu giấy tờ). Lý do: Operator không tốn công duyệt hồ sơ có email chưa ai chứng minh — mail kết quả KYC không tới được, và contract-service vẫn chặn tài khoản chưa xác minh email.

**Không có tính năng đổi email:** ai chiếm được tài khoản mà đổi được email là khoá được chủ thật ra ngoài. Realm đặt thuộc tính email chỉ admin sửa (người dùng không sửa trên account console Keycloak). Gõ sai email lúc đăng ký: đăng ký lại tài khoản mới (không cho sửa email trước khi xác minh, vì phải đồng bộ cả Keycloak). Tính năng đổi email đúng nghĩa (OTP tới địa chỉ mới + cập nhật Keycloak) là hướng phát triển, §8. **Sửa 03/12/2026 (D141):** đổi email có, nhưng **chỉ** qua luồng khôi phục bằng OTP số điện thoại (§14) — kẻ chiếm tài khoản không có số điện thoại thì không đổi được.

**Tài khoản chưa xác minh email bị xoá sau 24 giờ:** Keycloak không cho trùng email (`duplicateEmailsAllowed: false`), nên một tài khoản gõ nhầm hoặc cố tình chiếm `a@gmail` sẽ chặn chủ thật đăng ký. Job định kỳ ở user-service (vài phút/lần) xoá tài khoản **tự đăng ký** (realm role BUYER/SELLER) tạo quá 24 giờ mà chưa xác minh email (`UNVERIFIED_ACCOUNT_MAX_AGE`, demo `PT10M`): tài khoản Keycloak và hồ sơ user-service. Hạn tính cố định từ lúc tạo tài khoản Keycloak; gửi lại mã không gia hạn. Tài khoản đã xác minh, nhân viên và seed không bao giờ tự xoá. Cách làm (D59, 20/11/2026, #448):
- user-service có client Keycloak riêng `user-service` (confidential, service account, chỉ `realm-management` `view-users` + `manage-users`, secret `KEYCLOAK_USER_SERVICE_SECRET`);
- bản ghi gốc của việc xác minh là DB user-service (`verified_email`, `email_verified_at`); cờ `emailVerified` bên Keycloak là bản sao. Nhập đúng OTP → ghi DB rồi đặt `emailVerified = true` bên Keycloak **một lần**; Keycloak lỗi thì chỉ log, người dùng vẫn thành công (không outbox, không job báo lại riêng — realm `verifyEmail: false`, không chỗ nào đọc claim `email_verified`);
- job hỏi Keycloak các user `emailVerified = false` tạo trước mốc cắt rồi lọc realm role BUYER/SELLER (role `view-users` không liệt kê được thành viên của role) → bắt được cả người bỏ ngang trước onboarding (chưa có hồ sơ bên user-service). Trước khi xoá từng người, job khoá và đọc hồ sơ user-service: hồ sơ ghi đã xác minh (Keycloak lỡ cập nhật) → đặt lại cờ Keycloak, không xoá; còn lại → xoá hồ sơ + challenge rồi xoá tài khoản Keycloak cuối cùng trong cùng transaction (Keycloak lỗi → hồ sơ giữ nguyên, lần sau thử lại). Confirm khoá cùng dòng hồ sơ trước nên không chạy chen được;
- giấy tờ KYC: xoá từng file ở file-service và đánh dấu dòng đã gỡ, xong mới xoá dòng, hồ sơ và tài khoản Keycloak; file-service hoặc Keycloak lỗi → giữ tài khoản, lần sau thử lại (#502);
- trang đăng ký Keycloak báo khi trùng email: "Email này đang chờ xác minh bởi một đăng ký khác. Nếu đây là email của bạn, thử lại sau 24 giờ."

## 3. Enforcement Matrix

| Hành động | KYC/thẩm quyền | Reputation lock | Failure policy |
|---|---|---|---|
| Xem public listing/price/reputation | Không gate | Không gate | N/A |
| Tạo listing | `VERIFIED` và authorization còn hạn | Không cho nếu đang khoá | **Fail-closed (sửa 18/07/2026, round 2):** user-service down → 503, không tạo. Fail-open cũ tự mâu thuẫn — lúc dependency chết caller không biết CẢ 3 điều kiện mà vẫn cho qua, người chưa KYC/đang khoá tạo được listing đúng lúc đó. Listing không khẩn cấp tới mức hy sinh policy; giờ MỌI gate eligibility đều fail-closed, nhất quán với `sign()` |
| Tạo offer | `VERIFIED` và authorization còn hạn | Không cho nếu đang khoá | Cùng chính sách create listing — fail-closed (18/07/2026) |
| Ký hợp đồng | `VERIFIED` và authorization còn hạn | Không cho nếu đang khoá | **Fail-closed**; circuit breaker fallback phải reject |
| Operator/Arbitrator/Admin/Inspector workflow | Role + ownership riêng | Không dùng seller/buyer lock | Enforce ở service sở hữu use case |

Gate nằm tại use-case của `product-service`/`contract-service`, không nằm ở Gateway. Gateway chỉ xác thực JWT và truyền identity.

## 4. API & DTO Boundary

### 4.1 End-user API — qua Gateway

| Method | Path | Quyền | Response/ý nghĩa |
|---|---|---|---|
| `POST` | `/api/v1/users/register` | Authenticated | Idempotent theo Keycloak `sub`; tạo `PENDING` nếu mới. Email lấy từ body, lưu **chưa verify** và **gửi OTP ngay** (§4.4) → 201 kèm `verificationEmailSent`, `verificationCodeExpiresAt`; email đã có account khác verify → 409 `EMAIL_ALREADY_CLAIMED` (chỉ khi tạo mới) |
| `POST` | `/api/v1/users/me/email-verification` | Chính chủ | **Gửi lại** OTP 6 số tới contact email → 202 `{expiresAt}` (§4.4) |
| `POST` | `/api/v1/users/me/email-verification/confirm` | Chính chủ | Body `{code}`; đúng mã → 200 `UserProfileResponse` với `emailVerified: true` (§4.4) |
| `GET` | `/api/v1/users/me` | Chính chủ | `UserProfileResponse` đầy đủ contact/KYC/authorization/lock, kèm `emailVerified` |
| `GET` | `/api/v1/users/{userId}` | Authenticated | `PublicUserResponse`: `userId`, `organizationName`, `role`, `verificationStatus`; **không email/phone/address** |

Reputation công khai không nhét vào DTO này; client gọi `GET /api/v1/reputation/{userId}/public-summary` ở service sở hữu.

### 4.2 KYC API — qua Gateway, role `OPERATOR` (sửa 12/10/2026 theo SRS v1.6 — bỏ ADMIN fallback; matrix quyền ở `data-governance-phase2-design.md` §5.4)

| Method | Path | Ý nghĩa |
|---|---|---|
| `GET` | `/api/v1/admin/users?verificationStatus=PENDING` | Hàng đợi duyệt — chỉ `userId`, `organizationName`, `role`, `verificationStatus`; không contact, không metadata quyết định (**19/10/2026, #155**). Chỉ liệt kê hồ sơ **đã xác minh email**; `verify`/`reject` hồ sơ chưa xác minh → 409 (**13/11/2026, D45**, §2.3) |
| `GET` | `/api/v1/admin/users/{userId}` | Xem đầy đủ hồ sơ KYC — **mỗi lần gọi ghi 1 dòng read-audit** (governance §8) trước khi trả data; ghi audit lỗi → không trả data. Không tìm thấy → 404, không ghi audit (**19/10/2026, #155**) |
| `POST` | `/api/v1/admin/users/{userId}/verify` | Body **bắt buộc có key** `authorizationExpiresAt` — giá trị là instant theo giấy thật hoặc `null` tường minh (vô thời hạn). Thiếu key → 400 (**bổ sung 12/10/2026**, phát hiện ở PR #151: body `{}` từng được hiểu là vô thời hạn — Operator quên nhập thành cấp quyền vĩnh viễn) |
| `POST` | `/api/v1/admin/users/{userId}/reject` | Body chứa `reason` bắt buộc |

Mọi quyết định ghi audit metadata; việc đưa quyết định KYC vào hash chain là enhancement, không phải Phase 2 golden flow.

**Read-audit (19/10/2026, #155):** response của `verify`/`reject` chỉ trả kết quả quyết định (`userId`, `verificationStatus`, thời điểm, actor, lý do), không contact — chi tiết hồ sơ chỉ đọc được qua `GET /{userId}`, nên đó là cửa đọc Restricted duy nhất và luôn có vết. Log nằm ở bảng append-only `kyc_read_audit` trong `user_db` `{actor_id, actor_role, resource_type=KYC_PROFILE, resource_id, case_context, accessed_at}`. **Known limitation:** chưa có job xoá log quá 2 năm; `case_context` để null vì KYC chưa có case ID.

### 4.2b Role assignment API — qua Gateway, role `ADMIN` (mới 13/10/2026, #161; contract `assignUserRole` trong `golden-flow-api.yaml`)

> **Bỏ 03/12/2026 (D141):** role cố định theo tài khoản, không còn API đổi role — xem §13. Phần dưới giữ làm lịch sử; code gỡ ở #875.

| Method | Path | Ý nghĩa |
|---|---|---|
| `PUT` | `/api/v1/admin/users/{userId}/role` | Body `{"role": "<BUYER\|SELLER\|ADMIN\|INSPECTOR\|OPERATOR\|ARBITRATOR>"}`, field lạ → 400; user không tồn tại → 404 |

- **Một account một role** (cột `role` đơn trị) — tổ hợp `OPERATOR` + `ARBITRATOR` không biểu diễn được trong `user_db`. Lỗ hổng còn lại là **đổi thẳng** `OPERATOR` ↔ `ARBITRATOR` (người vừa propose đổi role rồi tự approve) → **409 `ROLE_SEPARATION_VIOLATION`**, rule nằm ở domain (`UserProfile.assignRole`). Cần người khác thì dùng account khác. Gán lại đúng role hiện tại → no-op.
- Token mang cả 2 role cũng bị chặn: `HeaderAuthenticationFilter` trả 403 cho **mọi request** có `X-User-Role` (realm roles từ JWT) chứa cả `OPERATOR` và `ARBITRATOR` — gồm cả `register`, nên không lặng lẽ chọn role đầu tiên.
- **Không ADMIN fallback:** ADMIN chỉ gán role, không được gọi KYC (§4.2) hay bất kỳ action OPERATOR/ARBITRATOR nào trong user-service (governance §5.2/§5.4).
- **Không tự đổi role (chốt 25/10/2026, #215):** actor = target → **403**, kể cả gán lại đúng role hiện tại; mỗi lần đổi role ghi `actorId` (từ principal, không từ header thô) cùng role cũ/mới và thời điểm vào bảng append-only `role_change_audit` (V8), cùng transaction với update role; gán lại đúng role hiện tại (no-op) không ghi. Lần gán bị từ chối vì `ROLE_SEPARATION_VIOLATION` cũng ghi vào bảng này kèm actor (#261, V10 cột `outcome` = `REJECTED_ROLE_SEPARATION`, `new_role` = role được yêu cầu, role của profile không đổi); row đổi role thật có `outcome = APPLIED`. Chặn một ADMIN tự chuyển sang ARBITRATOR/OPERATOR rồi hành động trên chính hệ thống mình quản trị.
- **Known limitation:** endpoint chỉ đổi role trong `user_db`, chưa đồng bộ realm role sang Keycloak (cần Keycloak admin client — follow-up). Tới lúc đó ADMIN gán realm role trên Keycloak bằng tay và realm export không seed account nào mang cả 2 role.

### 4.3 Internal API — tuyệt đối không route qua Gateway

`GET /internal/v1/users/{userId}` trả `InternalUserInfoResponse`:

```json
{
  "userId": "...",
  "organizationName": "...",
  "email": "...",
  "emailVerified": true,
  "role": "BUYER",
  "verificationStatus": "VERIFIED",
  "authorizationExpiresAt": "2027-06-30T16:59:59.999Z",
  "lockedUntil": null,
  "recoveryPending": false,
  "phone": "0912345678"
}
```

`phone` (01/01/2027, D186, planned): số điện thoại trong hồ sơ, đúng như đã lưu, `null` khi chưa có. Chỉ contract-service dùng, để hai bên của hợp đồng đang `ACTIVE` liên lạc giao hàng (`getCounterpartyContact`, Điều khoản sử dụng 9.1). Không ghi số này ra log.

`recoveryPending` (30/12/2026, #876, planned): `true` khi tài khoản có yêu cầu khôi phục ở `WAITING`/`OBJECTED` (§14); contract-service từ chối ký. Thiếu field = `false` cho tới khi #876 xong.

`GET /internal/v1/users/inspectors/eligible` (bổ sung 27/10/2026, #208) trả mảng `[{"userId": "..."}]` — pool để inspection-service chọn assignee Level 1.5 (#160). Eligible = role `INSPECTOR` + `verificationStatus = VERIFIED` + `authorizationExpiresAt` `NULL` hoặc lớn hơn hẳn clock UTC của user-service. Không lọc reputation lock. Pool rỗng → `200 []`.

Chỉ service identity (mTLS/service token; Phase 2 có thể dùng `SERVICE_INTERNAL_SECRET`) được gọi. Không tái dùng `UserInfoResponse` public cho Feign vì đó là nguyên nhân KI-3.

**`emailVerified` + `email` = `null` khi user chưa verify email (13/11/2026, #344).** Response có thêm `"emailVerified": true|false`. Chưa verify → `emailVerified: false` và `email: null` (caller không bao giờ nhận địa chỉ chưa chứng minh). Caller dựa vào `emailVerified` để trả lỗi rõ ràng "email chưa xác minh", không suy từ email null. Hiện tại contract-service fail-closed với lỗi hồ sơ bên ký (`SignerEligibility`, `CreateContractUseCase`), product-service `ProposeCategory` trả 503; cả hai là follow-up.

### 4.4 Xác minh email (chốt 13/11/2026, #344; thay bản 11/11)

Từ #314 email đăng ký đến từ body, không còn từ JWT, nên không có gì chứng minh địa chỉ thuộc về người gọi. **Chọn OTP ở user-service** (quyết định team lead 13/11), không bật `verifyEmail` của Keycloak: user-service không thấy JWT, nên muốn đối chiếu email body với email Keycloak đã verify thì gateway phải inject lại header email (đi ngược quyết định bỏ `X-User-Email`, api-gateway design §2), và realm chưa có SMTP. #393 (lấy email từ token) bị thay bởi quyết định này.

**Xác minh email là một phần của đăng ký** (§2.3 bước 3): mã được gửi ngay khi hồ sơ được tạo, đăng ký chỉ hoàn tất khi nhập đúng mã. Không phải production nên không có "user cũ chưa verify"; tài khoản demo bắt đầu ở trạng thái đã verify (seed data, hoặc script demo xác nhận qua MailHog).

**Register gửi mã đầu tiên**
- Profile **mới**: lưu email body vào `contactInfo` ở trạng thái **chưa verify**, commit, rồi gửi mã theo luồng "Gửi mã" bên dưới (cùng luật hết hạn/cooldown).
- Register trả **201** kể cả khi gửi mã lỗi, vì profile đã commit. Response là profile kèm `verificationEmailSent` và `verificationCodeExpiresAt`. Gửi lỗi → `verificationEmailSent: false`, không có `verificationCodeExpiresAt`, client vào màn nhập mã và bấm gửi lại. Profile đã tồn tại (200) không có hai field này.
- **Idempotent register không đổi:** profile đã tồn tại → trả nguyên profile (200), không kiểm tra email body, **không gửi mã mới**.
- Email body đã có account khác verify → **409 `EMAIL_ALREADY_CLAIMED`**, không tạo profile (chỉ khi tạo mới). **Chấp nhận** việc response này cho một user đã đăng nhập biết địa chỉ đó đã có người verify: register cần JWT, tức là đã có tài khoản Keycloak, và trang đăng ký Keycloak vốn báo trùng email (`duplicateEmailsAllowed: false`, §2.3). Chuyển check sang request/confirm cũng không che được, vì register tự gửi mã nên vẫn phải báo lại cùng thông tin. Message không lộ user nào đang giữ địa chỉ.

**Gửi mã** (register, và `POST /me/email-verification` chỉ còn dùng để **gửi lại**)
- Mã 6 số ngẫu nhiên (`SecureRandom`), lưu `HMAC-SHA256(code, pepper)` trong `email_verification_challenge` (mỗi user tối đa 1 dòng; yêu cầu mới thay dòng cũ), hết hạn sau `expiry-seconds` (600), tối đa `max-attempts` (5) lần nhập sai. Gửi lại sớm hơn `resend-cooldown-seconds` (60) tính từ lần gửi trước → 409 `VERIFICATION_RESEND_TOO_SOON`; challenge đã hết hạn (kể cả bị expire vì gửi lỗi) thì không tính cooldown.
- **Commit trước, gửi sau** (không giữ transaction trong lúc gọi HTTP; giống contract-service #355):
  1. Transaction: kiểm tra chưa verify, địa chỉ chưa bị claim, cooldown; lưu challenge mới. Commit.
  2. Ngoài transaction: gửi đồng bộ qua `POST /internal/v1/notifications/otp-email` với `purpose: VERIFY_EMAIL` (không `contractId`/`signedContentHash`).
  3. Notification không nhận → transaction mới **expire challenge vừa tạo** (điều kiện `code_hash` khớp, không đụng challenge của một request mới hơn), trả 503 (resend) hoặc `verificationEmailSent: false` (register). Mã cũ (nếu có) đã bị thay ở bước 1, không dùng lại được.
- Log chỉ có `requestId`, không mã, không địa chỉ.

**Xác nhận** (`POST /me/email-verification/confirm`)
- **Một transaction, khoá dòng profile (`user_profiles`) trước, rồi dòng challenge** (cả hai `SELECT … FOR UPDATE`). Dòng profile là khoá theo user: luôn tồn tại, còn dòng challenge có thể chưa có (user đăng ký trước V11, hoặc register bị từ chối gửi mã đầu với EMAIL_ALREADY_CLAIMED); khi không có dòng, InnoDB chỉ lấy gap lock, hai request cùng lấy được rồi cùng INSERT → deadlock/duplicate key. Các confirm song song của cùng user chạy lần lượt, mỗi lần thấy `attempts_left` mới nhất, nên mỗi lần đoán sai đều tốn một lượt, không ai được đoán miễn phí. Không dùng UPDATE trừ lượt nguyên tử: ở REPEATABLE READ, khi UPDATE không trúng dòng thì lần đọc lại để phân loại lỗi chỉ thấy snapshot cũ, đằng nào cũng phải đọc có khoá. Transaction không gọi HTTP nên khoá giữ rất ngắn. Resend khoá theo đúng thứ tự profile → challenge, nên cooldown không bị hai request vượt cùng lúc và resend chạy song song với confirm không deadlock.
- Thứ tự kiểm tra: đã verify → 409 `EMAIL_ALREADY_VERIFIED`; chưa xin mã → 409 `VERIFICATION_NOT_REQUESTED`; hết hạn hoặc mã gửi tới địa chỉ khác contact email hiện tại → 409 `VERIFICATION_EXPIRED`; hết lượt → 409 `VERIFICATION_ATTEMPTS_EXHAUSTED`.
- **Sai mã:** trừ một lượt, use case trả **kết quả bị từ chối** (còn bao nhiêu lượt), không throw, nên lượt sai commit cùng transaction; web layer map sang 400 `VERIFICATION_CODE_INVALID`. Không dùng `noRollbackFor`.
- **Đúng mã:** kiểm tra địa chỉ chưa bị claim, ghi `verified_email` + `email_verified_at`, xoá challenge.
- **Transaction boundary theo D44:** `application`/`domain` không có `@Transactional`/`TransactionTemplate`; use case gọi port `TransactionRunner`, implementation ở infrastructure.

**Địa chỉ đã có người verify:** `user_profiles.verified_email` UNIQUE (không phân biệt hoa thường theo collation). Nhiều user có thể *đăng ký* cùng địa chỉ chưa verify; **ai xác nhận trước thì sở hữu**. Sau đó register mới, gửi lại hoặc xác nhận cho địa chỉ đó → 409 `EMAIL_ALREADY_CLAIMED` (unique key chặn cả hai confirm chạy song song). Tài khoản chưa verify bị dọn sau 24 giờ (§2.3).

**Không gửi tới địa chỉ chưa verify**
- Mọi recipient lấy từ `UserProfile.verifiedContactEmail()`. `notification.user_kyc_result_requested` và `notification.user_lock_changed_requested` **không được publish** khi chưa verify (quyết định KYC/lock vẫn áp dụng; user xem trên `/me`).
- Internal API trả `email: null` **và** `emailVerified: false` (§4.3), để caller phân biệt "chưa verify" với dữ liệu thiếu và trả lỗi rõ ràng. Follow-up: contract-service (create/sign) và product-service (`ProposeCategory`) dùng `emailVerified` thay vì suy từ email null.
- Không có tính năng đổi email (§2.3, D47). `UserProfile.updateContactInfo` vẫn giữ invariant: đổi sang địa chỉ khác thì xoá trạng thái verify.

**Thứ tự merge:** (1) contract change trên `contracts/344-email-verification` (`OtpEmailRequest.purpose: VERIFY_EMAIL`, response register, `emailVerified` trên internal DTO); (2) notification-service nhận `purpose: VERIFY_EMAIL` + template (owner khác); (3) PR này. Thiếu (2) thì mọi lần đăng ký đều không gửi được mã.

## 5. Events

| Event | Publisher | Consumer | Payload tối thiểu |
|---|---|---|---|
| `notification.user_kyc_result_requested` | user-service | notification-service | `{eventId, userId, recipientEmail, organizationName, result: VERIFIED\|REJECTED, reason?, decidedAt}` |
| `reputation.locked` | reputation-service | user-service | `{eventId, userId, lockedUntil, reasonCode, lockRevision, occurredAt}`; `reasonCode` = `breachReasonCode` gây lock (13/11/2026, D53); không mang email |
| `reputation.unlocked` | reputation-service | user-service | `{eventId, userId, effectiveLockedUntil (nullable), reasonCode, lockRevision, occurredAt}`; `reasonCode` ∈ `EXPIRED`/`UNLOCKED_EARLY` (13/11/2026, D53); **sửa 17/07/2026** — mang effective lock còn lại do reputation tính lại (đóng edge case nhiều lock chồng nhau); không mang email |
| `notification.user_lock_changed_requested` | user-service | notification-service | `{eventId, sourceEventId, userId, recipientEmail, action: LOCKED\|UNLOCKED, effectiveUntil?, reasonCode}` |

Email trong event là routing data nội bộ RabbitMQ, không được expose qua API/log plaintext ngoài nhu cầu vận hành. `recipientEmail` luôn là email **đã verify**; chưa verify thì không publish 2 command notification ở trên (§4.4, #344).

## 6. Database Migration

Migration additive trên `user_db`:

```sql
ALTER TABLE user_profiles
  MODIFY role ENUM('SELLER','BUYER','ADMIN','INSPECTOR','OPERATOR','ARBITRATOR') NOT NULL,  -- OPERATOR 18/07, ARBITRATOR 12/10/2026 (SRS v1.6)
  ADD COLUMN authorization_expires_at DATETIME(6) NULL,
  ADD COLUMN locked_until DATETIME(6) NULL,
  ADD COLUMN verified_by_actor_id VARCHAR(255) NULL,  -- SỬA 18/07/2026: đổi tên từ verified_by_admin_id —
                                                      -- OPERATOR cũng duyệt KYC (governance §5), tên cũ nói dối
  ADD COLUMN last_lock_revision BIGINT NOT NULL DEFAULT 0,  -- ordering lock events, §2.2 (18/07/2026)
  ADD COLUMN verified_at DATETIME(6) NULL,
  ADD COLUMN rejection_reason TEXT NULL;

CREATE TABLE user_event_idempotency (
  event_id VARCHAR(255) PRIMARY KEY,
  processed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
);
```

Không thêm credential, password hoặc Keycloak token vào `user_db`.

**Triển khai từng phần (20/10/2026, #107):** `V6__add_locked_until.sql` chỉ thêm `locked_until` để `GET /internal/v1/users/{userId}` trả đúng lock projection. `last_lock_revision` và `user_event_idempotency` đi cùng consumer `reputation.locked/unlocked` (chưa có issue). Cột `locked_until` không nằm trong UPDATE của JPA (`updatable = false`) — consumer phải ghi bằng câu UPDATE riêng (atomic với `last_lock_revision`, §2.2), giá trị theo UTC; save KYC không bao giờ ghi đè lock.

**Consumer lock (01/11/2026, #260):** `V9__add_lock_revision_and_processed_event.sql` thêm `last_lock_revision` và bảng `processed_event` của `shared/java-eventing` thay cho `user_event_idempotency` ở trên (một schema dedupe chung mọi service). Queue `user-svc.reputation` bind `reputation.locked` + `reputation.unlocked` trên exchange `agricontract.reputation` (DLQ `user-svc.reputation.dlq` qua `agricontract.user.dlx`, giữ routing key gốc nên bind cả hai key; `DlqMonitor` log WARN khi DLQ có message, tắt bằng `user.dlq-monitor.enabled`). Theo frozen contract, `reputation.unlocked` cũng mang `lockRevision` và cũng bị kiểm revision. `notification.user_lock_changed_requested` không có field `sourceEventId` trong payload frozen: eventId nguồn nằm ở `causationId` của envelope; `effectiveUntil` là `locked_until` đã lưu sau khi apply. Event cho `userId` không tồn tại: log WARN rồi ack, không vào DLQ.

**Xác minh email (11/11/2026, #344):** `V11__add_email_verification.sql` thêm `user_profiles.verified_email` (UNIQUE) + `email_verified_at`, và bảng `email_verification_challenge` (PK `user_id`, `email`, `code_hash` CHAR(64), `sent_at`, `expires_at`, `attempts_left`). Không backfill: profile cũ đều chưa verify. V10 thuộc #261, merge trước.

## 7. Security & Failure Modes

- Downstream chỉ tin identity headers khi có gateway/internal secret hợp lệ; client không được tự tiêm header.
- `/users/{userId}` không trả contact info. Chính chủ dùng `/me`; service dùng `/internal`.
- `sign()` fail-closed nếu user-service unavailable hoặc response không xác định được verification/lock state.
- Event lock/unlock xử lý idempotent; ordering theo `lockRevision` **persist trong `last_lock_revision`** (**sửa 18/07/2026** — `occurredAt` 17/07 chưa đủ: không persist thì restart xong không còn gì để so, và timestamp dính clock skew). Unlock không clear mù — set theo `effectiveLockedUntil` (§2.2).
- Operator không được tự đặt `authorizationExpiresAt` theo hằng số platform; phải đọc từ giấy thật, `NULL` chỉ cho vô thời hạn. "Vô thời hạn" phải là lựa chọn chủ động (gửi `null`), không bao giờ là default khi thiếu field.

## 8. Known Limitations / Out of Scope

- Checklist giấy tờ chi tiết theo từng loại hình pháp nhân cần legal review khi làm form thật.
- **Tài khoản ngân hàng (D142):** tra tên chủ tài khoản là giả lập (bank mock); bước tổ chức ký với ngân hàng cho phép phong tỏa/trích tiền theo lệnh của sàn không mô phỏng.
- Tự động đối soát giấy phép/đăng ký doanh nghiệp với cơ sở dữ liệu Nhà nước ngoài scope; Operator duyệt thủ công.
- `lockedUntil` là eventually consistent projection; cửa sổ trễ event nhỏ vẫn tồn tại. Hành động rủi ro cao `sign()` có sync check/fail-closed để thu hẹp.
- mTLS là hướng production; scope đồ án có thể dùng internal secret trong network cô lập.
- **Không tự đổi email (13/11/2026, D47; sửa 03/12/2026, D141).** Người dùng không tự đổi trong ứng dụng; gõ sai lúc đăng ký thì đăng ký lại. Đổi email chỉ qua khôi phục bằng OTP số điện thoại (§14).
- **Chiếm SIM (D141):** kẻ gian làm lại SIM bằng CCCD giả ở nhà mạng thì qua được OTP SMS; lưới đỡ là thông báo về email cũ và thành viên tổ chức (§14).
- **Email người đại diện do người nộp tự khai, không xác minh được (D149).** Không nguồn chính thức nào cho email người đại diện (Casso không trả người đại diện). Người nộp gian khai email của chính mình thì thư báo + link thu hồi về tay họ. Lớp chặn chính vẫn là 2 OPERATOR đối chiếu giấy ủy quyền với người đại diện trên ĐKKD (§10.4); người đại diện thật thu hồi được bất cứ lúc nào qua form công khai (§10.5). Thư báo chỉ bắt được ca người nộp khai email thật.
- **ADMIN tạo nhân viên ảo (D141):** không chặn, chỉ không giấu được (chuỗi hash + mail ADMIN khác, §13); production nên bắt 2 ADMIN.
- **Tài khoản chưa xác minh giữ tối đa 24 giờ.** Trong khoảng đó chủ thật của địa chỉ bị chiếm chỗ không đăng ký được; họ được báo thử lại sau 24 giờ (§2.3).

- **Không viết code chuyển dữ liệu sang mô hình tổ chức (D132):** chưa có người dùng thật, seed demo viết lại. Khi có dữ liệu thật: mỗi user cũ → tổ chức tạm chờ bổ sung MST, xung đột (trùng tên công ty, thiếu MST, xung đột đại diện) vào hàng chờ OPERATOR; giữ lịch sử hợp đồng và người ký.
- v1 mỗi tài khoản thuộc đúng một tổ chức; tổ chức không vừa mua vừa bán.

## 9. Status — User-service Design

**Chốt:** user-service sở hữu profile/KYC/authorization và cache lock; Keycloak sở hữu credential; contract-service sở hữu Signature. Public/internal DTO tách hẳn để đóng KI-3. Enforcement ở use-case, không ở Gateway; `sign()` fail-closed. Events KYC và lock đủ dữ liệu cho notification nhưng không làm notification gọi sync ngược. **Cập nhật 17/07/2026:** `reputation.unlocked` mang `effectiveLockedUntil` do reputation-service tính lại từ các `lock_entry` còn hiệu lực — đóng edge case user có nhiều lock chồng nhau bị mở khoá nhầm khi unlock sớm 1 lock; cả 2 event lock/unlock thêm `occurredAt` cho ordering (§2.2, §5, §7).

---

*Design bổ sung: 16/07/2026 · Sync role SRS v1.6: 12/10/2026 ·  Rà soát cross-service + sửa: 17/07/2026 · Chưa code · Sẵn sàng đồng bộ vào SDS/Architecture ở lần regenerate kế tiếp.*

---

## 10. Tổ chức, thành viên và quyền ký (mới 02/12/2026 — D132)

**Bên giao dịch là tổ chức, không phải tài khoản.** Hợp đồng ký giữa 2 tổ chức; người bấm ký là thành viên có quyền ký, tên và căn cứ đại diện của họ được ghi vào chữ ký. Uy tín, khoá uy tín, tiền cọc và tài khoản ngân hàng đều theo tổ chức. Nhân viên nghỉ việc thì hợp đồng vẫn thuộc công ty, đồng nghiệp theo dõi tiếp.

Mô hình này thay cho `UserProfile.organizationName` (chữ tự do) và `authorizationExpiresAt` theo tài khoản ở §2. Dữ liệu cũ không chuyển: chưa có người dùng thật, seed demo viết lại theo mô hình tổ chức cho cả buyer lẫn seller rồi reset DB. Khi có dữ liệu thật thì chuyển theo cách "mỗi user cũ → tổ chức tạm chờ MST, xung đột vào hàng chờ OPERATOR" (Known Limitation §8).

### 10.1 `Organization`

| Field | Ghi chú |
|---|---|
| `organizationId` | UUID |
| `taxCode` | MST chuẩn hoá (`^[0-9]{10}(-[0-9]{3})?$`), **UNIQUE** kể cả hai hồ sơ nộp cùng lúc |
| `type` | `ENTERPRISE` (doanh nghiệp/HTX — ĐKKD) \| `HOUSEHOLD` (hộ kinh doanh/cá nhân — giấy ĐK hộ KD hoặc CCCD; chủ hộ là đại diện) |
| `tradingRole` | `BUYER \| SELLER` — **vai trò gắn với tổ chức**, mọi thành viên theo vai trò này, chọn lúc đăng ký, đổi phải OPERATOR duyệt. Không có tổ chức vừa mua vừa bán |
| `legalName`, `address` | Theo giấy tờ đã duyệt |
| `legalRepresentative` | Tên, số giấy tờ (đã che bớt khi hiển thị), email/SĐT liên hệ do người nộp khai; `userId` nullable — **không bắt buộc có tài khoản** (§10.5) |
| `status` | `PENDING_REVIEW \| VERIFIED \| REJECTED \| SUSPENDED` |
| `taxVerification` | Kết quả Casso gần nhất (§11) |
| `bankAccount` | Tài khoản ngân hàng đứng tên tổ chức: `bankCode`, số tài khoản, tên chủ tài khoản tra được (D142, §10.6c). Tiền khoá và tiền nhận đều đi qua tài khoản này; bank-service giữ tài khoản giả lập tương ứng (#797) |

Tài khoản Keycloak vẫn mang realm role `BUYER`/`SELLER`, nhưng role phải **trùng `tradingRole` của tổ chức** mà tài khoản là thành viên. v1: mỗi tài khoản thuộc đúng một tổ chức.

### 10.2 `Membership` và 3 quyền

| Quyền | Được làm | Ai cấp |
|---|---|---|
| `ADMINISTER` (quản trị) | Mời, gỡ thành viên; gán/thu hồi quyền giao dịch | Người đại diện theo pháp luật, hoặc qua giấy ủy quyền đã duyệt |
| `TRADE` (giao dịch) | RFQ, chat, tạo offer, tạo/sửa/mở lại tin bán (D169; đóng tin thì không cần), xác nhận cân/nhận hàng, mở tranh chấp, nộp bằng chứng | Quản trị bấm trên app, **không cần OPERATOR** |
| `SIGN` (ký) | Ký hợp đồng; đồng ý sửa điều khoản sau ký, điều chỉnh giá; chấm dứt/thay thế hợp đồng; đồng ý tất toán tranh chấp | **Chỉ** qua hồ sơ ủy quyền được 2 OPERATOR duyệt (maker-checker, §10.4) — quản trị không tự cấp |

Một người giữ được nhiều quyền. **Mọi thành viên xem hết** hợp đồng, RFQ, chat, gói bằng chứng của tổ chức; quyền chỉ quyết định bấm nút gì. Không có "người phụ trách hợp đồng": thông báo việc cần làm gửi cho mọi thành viên có quyền làm việc đó.

Ví dụ: Cty Tây Nguyên có Hùng (đại diện theo pháp luật: cả 3 quyền), Nam (quản trị + giao dịch, theo giấy ủy quyền), Lan và Tú (giao dịch). Tú nghỉ → Lan hoặc Hùng bấm nhận hàng thay ngay; quyền giao dịch không gắn với từng hợp đồng.

**Người đại diện theo pháp luật** đã xác minh luôn có đủ 3 quyền và không ai trong tổ chức gỡ được; đổi người đại diện phải nộp ĐKKD mới, 2 OPERATOR duyệt. Tổ chức vì vậy không bao giờ "không còn ai".

**Tự rời tổ chức (03/12/2026, #868):** thành viên bấm rời (`POST /api/v1/organizations/me/leave`): mọi quyền và ủy quyền hết ngay, tài khoản còn. Người đại diện theo pháp luật không tự rời được (phải đổi người đại diện), thành viên cuối cùng giữ `ADMINISTER` cũng không (409).

### 10.3 Quyền xét tại đúng lúc thao tác

Server kiểm quyền **mỗi lần** thao tác (kể cả phiên đăng nhập còn hạn): còn là thành viên không, còn quyền đó không, giấy ủy quyền còn hạn không, tổ chức có bị khoá uy tín không. contract-service, rfq-service, conversation-service gọi `checkOrganizationAuthorityInternal` (fail-closed, như lock check hiện có).

- Chữ ký/hành động làm lúc còn quyền **ràng buộc tổ chức mãi**, kể cả khi sau đó bị thu hồi.
- Hợp đồng đang chạy **không dừng** và **không "chuyển" cho ai** khi người ký mất quyền: hợp đồng vốn thuộc tổ chức. Việc cần quyền ký thì thành viên khác còn quyền làm; việc giao hàng hằng ngày chỉ cần quyền giao dịch.
- Tổ chức không còn ai có quyền ký: tổ chức tự xử lý (nộp ủy quyền mới). Hạn vẫn chạy như bên không làm nghĩa vụ — **không dừng hạn**, để không ai cố ý để hết hạn ủy quyền nhằm kéo dài thời gian. Hệ thống báo quản trị "không còn người ký, có N việc chờ ký".

### 10.4 Ủy quyền: cấp, hết hạn, thu hồi

- **Cấp quyền ký / quản trị qua giấy ủy quyền:** người nộp tải giấy ủy quyền (phạm vi, thời hạn). Một OPERATOR lập, một OPERATOR khác kiểm (maker-checker; người kiểm không có quan hệ lợi ích đã khai). Ghi lý do override nếu chấp nhận khi dữ liệu nguồn không khớp.
- **Giấy ủy quyền bắt buộc có hạn, tối đa 12 tháng.** Không nhận "vô thời hạn". Báo trước **7 ngày** và nhắc lại **2 ngày** cho người được ủy quyền, quản trị và người đại diện theo pháp luật. Đúng hạn tự chặn. Giấy mới duyệt lại như lần đầu; trong lúc chờ duyệt không ký được.
- **Thu hồi / gỡ thành viên:** quản trị hoặc người đại diện bấm trên app, **hiệu lực ngay, không cần OPERATOR** (chỉ làm giảm quyền). Gỡ thành viên = mất mọi quyền và quyền xem dữ liệu tổ chức. Việc đã làm giữ nguyên trong lịch sử, đứng tên người đó. Khoảng trống trước lúc bấm là rủi ro của tổ chức (Quy chế).
- Quản trị gỡ được thành viên khác nhưng không gỡ được người đại diện theo pháp luật.

### 10.5 Người đại diện theo pháp luật không bắt buộc có tài khoản

Giống ngân hàng: giám đốc ký giấy ủy quyền, nhân viên đi làm thủ tục.

- Người nộp (vd Nam) **phải khai email của người đại diện** (vd Hùng) — **không nhận SĐT** (09/12/2026, D149): thư cho Hùng có link thu hồi, mà SMS không chở được nội dung tự do (Mocean thay bằng mẫu cố định, chỉ giữ mã — notification §2.3); khai SĐT thì Hùng không bao giờ được báo. Hệ thống gửi cho Hùng dù Hùng không có tài khoản: khi Nam được cấp quyền ("Nam vừa được cấp quyền ký thay công ty" — chặn giấy giả), khi giấy sắp hết hạn, và (tuỳ chọn) khi có hợp đồng ký nhân danh công ty. Mỗi thông báo có link "Không phải tôi ủy quyền / Thu hồi ngay".
- **Thu hồi không cần tài khoản:** Hùng gửi công văn thu hồi có chữ ký qua form công khai `submitRepresentativeRequest` (hoặc email). OPERATOR đối chiếu tên + CCCD khớp người đại diện trên ĐKKD → **khoá ngay** người bị thu hồi (1 OPERATOR là đủ vì chỉ giảm quyền), ghi log + căn cứ.
- Hùng tạo tài khoản lúc nào cũng được: xác minh khớp ĐKKD → thành người gốc, đủ 3 quyền.
- Đổi người đại diện (thay giám đốc): nộp ĐKKD mới, 2 OPERATOR duyệt; trong lúc chờ, công ty có thể yêu cầu OPERATOR **tạm khoá khẩn cấp** người đại diện cũ (kèm căn cứ, ghi log).

### 10.6 Đăng ký lần đầu và lời mời

```text
Tạo tài khoản + xác minh email (D45/D47)
   ├─ email có lời mời → xem tên tổ chức + quyền được mời → chấp nhận → thành viên (xong)
   └─ không có lời mời
        → nhập MST → Casso trả tên/trạng thái → người nộp xác nhận "đúng công ty tôi"
        → chọn "Tôi là người đại diện theo pháp luật" | "Tôi được tổ chức ủy quyền"
        → tải ĐKKD (+ giấy ủy quyền, + email người đại diện nếu được ủy quyền — D149)
        → khai tài khoản ngân hàng của tổ chức → tra tên chủ tài khoản → xác nhận "đúng tài khoản công ty tôi" (D142)
        → LUÔN trả "Đã nhận yêu cầu. Bạn có thể theo dõi tiến độ trong hồ sơ cá nhân."
        → OPERATOR duyệt (2 người với quyền ký) → tổ chức VERIFIED
```

- **Phản hồi thống nhất:** với mọi MST hợp lệ, API và giao diện trả cùng một câu; người nộp chỉ thấy tiến độ yêu cầu của mình. Không lộ MST nào đã có trên sàn (chống dò danh sách khách hàng). Tên công ty Casso trả là dữ liệu sổ thuế công khai, không phải thông tin "đã có trên sàn".
- MST đã có tổ chức VERIFIED: OPERATOR xử lý yêu cầu như **xin gia nhập**, dùng lại hồ sơ pháp nhân, chỉ xét quan hệ + phạm vi ủy quyền của người nộp. Pháp nhân chưa xác minh: OPERATOR xác minh pháp nhân lần đầu (nhân viên được ủy quyền được phép mở hồ sơ lần đầu).
- Lời mời gắn email đã xác minh, có hạn 7 ngày; người nhận không nhập lại MST hay ĐKKD. Lời mời chỉ cấp `TRADE` (và `ADMINISTER` nếu người mời là người đại diện); không bao giờ cấp `SIGN`.
- Trạng thái hồ sơ để người dùng biết bước tiếp: `SUBMITTED`, `NEEDS_MORE_DOCUMENTS` (OPERATOR chỉ rõ chứng từ thiếu), `APPROVED`, `REJECTED`.

### 10.6b Việc của OPERATOR trên tổ chức đã duyệt (03/12/2026, #868)

- Tìm tổ chức: `GET /api/v1/admin/organizations` lọc `status`, `taxStatus` (vd `EXPIRED_RECHECK_REQUIRED` để gọi `recheckOrganizationTaxCode`), `q` theo tên/MST.
- `requestProfileChange` (đổi tên/MST) và `renewMyAuthorization` (giấy ủy quyền mới) vào chung hàng chờ duyệt tổ chức với kind `PROFILE_CHANGE` / `AUTHORIZATION_RENEWAL`, cùng maker-checker 2 OPERATOR. Không mở hàng chờ riêng.
- Tổ chức đã `VERIFIED` vẫn upload được `AUTHORIZATION_LETTER`/`OTHER` cho hồ sơ ủy quyền và đổi người đại diện; `BUSINESS_LICENSE` vẫn 409 `PROFILE_VERIFIED`. Hiện tại tổ chức đã duyệt bị kẹt: nộp ủy quyền cần file nhưng upload bị chặn.

### 10.6c Tài khoản ngân hàng của tổ chức (03/12/2026, D142)

Ngoài đời tiền của bên mua/bán nằm ở tài khoản ngân hàng của chính tổ chức; sàn chỉ ra lệnh khoá/chuyển qua ngân hàng, **không giữ tiền và không có chức năng nạp tiền**. "Nạp tiền" = kế toán công ty chuyển tiền vào tài khoản công ty, xảy ra ở ngân hàng.

- **Khai lúc đăng ký:** người nộp nhập `bankCode` + số tài khoản. user-service gọi `POST /internal/v1/bank/account-name-lookups` (bank-service) lấy tên chủ tài khoản, trả cho người nộp qua `lookupBankAccountName` để xác nhận như với Casso; tên lệch tên pháp nhân thì vẫn nộp được nhưng hồ sơ mang tín hiệu bất thường (§10.7) cho OPERATOR. bank-service không trả lời → `503`, **chưa nộp được hồ sơ**, FE hiện "Dịch vụ hiện không khả dụng, vui lòng thử lại sau." (30/12/2026, D172); khác Casso (§11) vì OPERATOR không có nguồn nào để tra tay số tài khoản. Tài khoản phải đứng tên tổ chức (hộ kinh doanh: tên chủ hộ).
- **OPERATOR** thấy số tài khoản (đã che), tên chủ tài khoản tra được và kết quả so tên trong `OrganizationReview.submission`.
- **Tổ chức VERIFIED** → user-service publish `user.organization_bank_account_set` (outbox) → bank-service mở/gắn tài khoản giả lập cho tổ chức. Đổi tài khoản sau đó = `requestProfileChange` (kind `PROFILE_CHANGE`), OPERATOR duyệt rồi publish lại event; tiền đang khoá trong ký quỹ không đổi, chỉ các lần chuyển sau đi tài khoản mới. **Ai được gửi yêu cầu đổi (30/12/2026, D177):** người đại diện theo pháp luật; đại diện chưa có tài khoản trên sàn thì người đã đăng ký tổ chức (người nộp hồ sơ mở tổ chức), khi còn là thành viên và giấy ủy quyền còn hạn. Người khác, kể cả thành viên có `ADMINISTER` → `403 ORGANIZATION_PERMISSION_REQUIRED`.
- Thành viên xem tài khoản đã che (`MyOrganization.maskedBankAccount`) và số dư qua `getMyBankAccount` (bank-service).

### 10.7 Audit và chống hồ sơ giả

Mọi thao tác trên tổ chức, thành viên, ủy quyền, giấy tờ là audit event append-only (ai, vai trò, thời điểm, tổ chức, hành động, trước/sau ở mức cần, nguồn kiểm tra, lý do, mã yêu cầu); sửa = event điều chỉnh mới. Lưu hash file bằng chứng đã xem. Dấu hiệu bất thường (nhiều tài khoản cùng MST, giấy trùng hash, người đại diện không khớp, email/địa chỉ dùng cho nhiều pháp nhân, đổi thông tin liên tục) → hàng chờ enhanced review; không tự kết luận từ một tín hiệu.

### 10.8 Ảnh hưởng sang service khác

| Service | Thay đổi |
|---|---|
| contract-service | Bên hợp đồng = `buyerOrganizationId`/`sellerOrganizationId`; `sign()` và mọi hành động cần `SIGN` gọi `checkOrganizationAuthorityInternal` ở initiate **và** verify (signature §5); chữ ký lưu người ký + căn cứ đại diện; mỗi lần tạo/sửa điều khoản đọc `getOrganizationPartyDetailsInternal` (`legalName`, `taxCode`, `address`, `type` của tổ chức) để chụp vào `ContractTermsSnapshot.parties` (D143, contract-document §5c) — không trả tài khoản ngân hàng, không trả người đại diện; chặn buyer và seller cùng tổ chức |
| escrow / bank | Tiền cọc, thanh toán từ và về tài khoản của tổ chức (#797 đổi từ mỗi user sang mỗi tổ chức) |
| reputation-service | Điểm và khoá theo tổ chức; `reputation.locked/unlocked` mang `organizationId` |
| product-service | Listing thuộc tổ chức seller; `ListingResponse.sellerOrganizationId` |
| rfq / conversation | Mọi kiểm quyền dùng membership + quyền `TRADE` |

## 11. Casso — tra MST (mới 02/12/2026 — D133)

Casso (API `GET https://api.vietqr.io/v2/business/{MST}`, key do nhóm đã đăng ký) trả **MST, tên doanh nghiệp (kèm tên quốc tế/viết tắt nếu có), địa chỉ, trạng thái người nộp thuế** ("NNT đang hoạt động"…) cùng metadata nguồn (Cục Thuế, dữ liệu có thể trễ ~3 tuần). **Không có người đại diện hay chủ sở hữu.**

- Backend gọi (user-service), key nằm ở biến môi trường, **không** ở frontend. Gọi khi người nộp nhập MST trong luồng §10.6. **Không cần consent riêng (30/12/2026, D176):** không gửi MST ra ngoài thì không tra được, và MST của doanh nghiệp là thông tin công khai. Form ghi một dòng dưới ô MST cho người nộp biết: "Mã số thuế sẽ được tra qua dịch vụ bên ngoài (VietQR) để đối chiếu tên, địa chỉ và trạng thái hoạt động." Điều khoản sử dụng 2.2 cũng nói việc này.
- Lưu tối thiểu: MST, tên, trạng thái, `requestId`/thời điểm tra, nguồn, phiên bản tích hợp. Không lưu nguyên response; không trả raw response ra FE.
- Kết quả có hạn **30 ngày**, quá hạn → `EXPIRED_RECHECK_REQUIRED`. Casso lỗi → `SOURCE_UNAVAILABLE`, OPERATOR tra tay trên nguồn chính thức và ghi nguồn, URL/mã tra cứu, thời điểm, người tra, kết quả (`OPERATOR_VERIFIED`, không gọi là xác minh tự động).
- `tax_status: VALID_ACTIVE | INVALID | INACTIVE | SOURCE_UNAVAILABLE | EXPIRED_RECHECK_REQUIRED`.
- **Casso không thay OPERATOR:** chỉ chứng minh MST có thật, đang hoạt động, đúng tên. Người đại diện, quyền quản trị, quyền ký, giấy ủy quyền vẫn do OPERATOR đối chiếu ĐKKD/CCCD. Dữ liệu trễ nên công ty vừa giải thể vẫn có thể hiện "đang hoạt động".
- **OPERATOR tra lại (02/12/2026):** trong hồ sơ đang duyệt, OPERATOR bấm tra lại Casso (`recheckReviewTaxCode`) hoặc nhập kết quả tra tay khi Casso lỗi (`recordManualTaxLookup`, `method = OPERATOR_MANUAL`: nguồn, link/mã tra cứu, thời điểm, người tra). Với tổ chức đã xác minh, OPERATOR tra lại khi quá hạn 30 ngày (`recheckOrganizationTaxCode`, căn cứ: xác minh định kỳ ghi trong Điều khoản sử dụng); kết quả khác `VALID_ACTIVE` mở hồ sơ duyệt lại, không tự khoá tổ chức. Luật "trả cùng một câu" chỉ áp cho người nộp, không áp cho OPERATOR. Mọi lần tra ghi log.
- Không crawl MST hàng loạt, không có ô tìm MST tự do cho người ngoài.
- TODO: quota và điều khoản lưu dữ liệu theo hợp đồng key (chưa có tài liệu công khai — Cường kiểm dashboard).

## 12. Sổ consent bật/tắt (mới 02/12/2026 — D136)

Có 2 loại consent:

| Loại | Ví dụ | Lưu ở đâu |
|---|---|---|
| **Gắn hành động** — xác nhận 1 lần cho đúng hành động, không rút | ký, khai cân, khai bất khả kháng, tất toán tranh chấp | Giữ nguyên `ConsentEvidence` cùng hành động (contract-document-consent §4) |
| **Bật/tắt được** — còn hiệu lực tới khi rút | Điều khoản sử dụng + Quy chế, nhận giới thiệu theo RFQ, cho gửi thay listing, chia sẻ giấy tờ gốc với buyer của hợp đồng | **Sổ consent ở user-service** (mục này) |

Mã consent bật/tắt:

| Mã | Phạm vi (`scopeType`) | Ai bật | Ai kiểm trước khi làm |
|---|---|---|---|
| `TERMS_OF_USE` | `PLATFORM` | mọi tài khoản, khi đăng ký và khi có phiên bản mới | gateway/FE chặn dùng tiếp khi phiên bản active chưa được đồng ý |
| `RFQ_AUTO_INTRODUCTION` | `RFQ` | thành viên `TRADE` của tổ chức buyer | rfq-service ngay trước khi gửi giới thiệu |
| `LISTING_AUTO_INTRODUCTION` | `LISTING` | thành viên `TRADE` của tổ chức seller | rfq-service ngay trước khi gửi giới thiệu |
| `SHARE_ORIGINAL_DOCUMENTS` | `CONTRACT` | thành viên `TRADE` của tổ chức seller (tự cam kết đã được người đứng tên giấy tờ đồng ý) | audit-service khi đưa file gốc vào gói bằng chứng EUDR |

Câu chữ hiện hành (D145, 03/12/2026). Đây là nguồn duy nhất: user-service nạp nguyên văn vào file câu chữ, tự tính `statementHash`, trả qua `getConsentStatement`; FE chỉ hiển thị `text` từ API, không tự viết câu. Đổi câu = thêm phiên bản mới ở đây rồi ở file BE, không ghi đè.

| Mã | Phiên bản | Câu chữ | `documentUrl` |
|---|---|---|---|
| `TERMS_OF_USE` | `2026.12` | Tôi đã đọc, hiểu và đồng ý tuân thủ Điều khoản sử dụng nền tảng AgriContract, bao gồm quy chế giao dịch cà phê theo hợp đồng, cơ chế ký quỹ trung gian, quy trình giám định độc lập khi có bất đồng và nguyên tắc lưu trữ bằng chứng bất biến. | `/terms` (nội dung: `terms-of-use.md` bản 2026.12) |
| `RFQ_AUTO_INTRODUCTION` | `1.0` | Tôi đồng ý cho phép nền tảng tự động giới thiệu các nhà cung cấp phù hợp với nhu cầu mua (RFQ) đã đăng của tổ chức. | — |
| `LISTING_AUTO_INTRODUCTION` | `1.0` | Tôi đồng ý cho phép nền tảng tự động giới thiệu tin mở bán của tổ chức tới các bên mua có nhu cầu phù hợp. | — |
| `SHARE_ORIGINAL_DOCUMENTS` | `1.0` | Tôi đồng ý cho AgriContract đưa bản gốc giấy tờ pháp lý vùng trồng vào gói bằng chứng EUDR gửi cho bên mua của hợp đồng này, khi bên mua yêu cầu. Tôi cam kết đã được người đứng tên các giấy tờ này đồng ý cho chia sẻ. | — |

- Mặc định **tắt** với mọi mã trừ `TERMS_OF_USE` (bắt buộc để dùng sàn).
- Mỗi lần bật/tắt là một dòng mới, không sửa: ai bấm (`actorUserId`), tổ chức, mã, phạm vi, câu chữ đã hiển thị (`statementCode` + `statementVersion` + `statementHash`), `GRANTED`/`WITHDRAWN`, thời điểm. Trạng thái hiện tại = dòng mới nhất theo `(code, scopeType, scopeId)`.
- Consent theo phạm vi RFQ/listing/hợp đồng thuộc **tổ chức**, không thuộc riêng người bấm: Lan bật nhận giới thiệu cho RFQ-12 thì Nam cùng công ty tắt được.
- Câu chữ có phiên bản; đổi câu chữ = phiên bản mới, không ghi đè. Server tính lại `statementHash`, không tin hash từ client (như §4 consent hành động).
- **Kiểm "lúc này còn đồng ý không"** qua `checkConsentInternal` — đồng bộ, nhanh, các service gọi ngay trước khi làm (kể cả việc đã xếp hàng). user-service không trả lời được → coi như **không** đồng ý (fail-closed: không gửi giới thiệu, không chia sẻ file).
- Mỗi thay đổi ghi outbox `consent.changed` → audit-service đưa vào chuỗi hash (bằng chứng không sửa được). audit-service **không** giữ trạng thái để tra — kho bằng chứng không thành phụ thuộc đồng bộ của luồng giao dịch. Cùng khuôn với đổi role.
- Rút lại có hiệu lực ngay cho việc **sau** thời điểm rút; việc đã làm trước đó vẫn hợp lệ.
- **Chi tiết cho #851 (30/12/2026):** (1) `TERMS_OF_USE`: FE gọi `setConsent` ngay sau `registerUser`, không thêm field vào đăng ký; FE đọc trạng thái consent và chặn dùng tiếp khi phiên bản active chưa được đồng ý. (2) `checkConsentInternal` với scope `PLATFORM` → `400`, vì consent đó thuộc một người mà request không mang `userId`. (3) `setConsent` theo RFQ/listing/hợp đồng: user-service hỏi service sở hữu xem scope có thuộc tổ chức người gọi không, không tin client (nếu tin, tổ chức khác tắt/bật hộ được); không thuộc → `403`, service kia không trả lời → `503`, không ghi dòng nào. (4) Mã `409`: `CONSENT_STATEMENT_OUTDATED`, `CONSENT_CONTENT_MISMATCH` như consent hành động; rút `TERMS_OF_USE` → `CONSENT_NOT_WITHDRAWABLE`.

## 13. Tài khoản nhân viên do ADMIN quản lý (mới 03/12/2026 — D141)

Trước D141 tài khoản OPERATOR / ARBITRATOR / INSPECTOR / ADMIN chỉ có từ seed hoặc tạo tay trên console Keycloak; ADMIN chỉ đổi được role trong `user_db` (§4.2b) và không khoá được ai trên nền tảng. Mục này thay §4.2b.

**Tạo.** ADMIN nhập email, tên hiển thị và đúng **một** role nhân viên: OPERATOR, ARBITRATOR hoặc INSPECTOR (D141). Tài khoản ADMIN chỉ có từ seed hoặc console Keycloak — không ADMIN nào tạo được ADMIN qua app. user-service tạo user Keycloak (`emailVerified = true`, đúng 1 realm role) và hồ sơ `VERIFIED`; Keycloak gửi mail đặt mật khẩu (`UPDATE_PASSWORD`) — ADMIN không bao giờ cầm mật khẩu. Idempotent theo `Idempotency-Key`; email đã có tài khoản → 409.

**Role cố định theo tài khoản.** Bỏ API đổi role (`assignUserRole`). Người đổi việc → ADMIN khoá tài khoản cũ và tạo tài khoản mới. BUYER/SELLER không bao giờ thành nhân viên (tài khoản tự đăng ký chỉ mang BUYER/SELLER, §2.3). Lý do: luật cấm đổi thẳng OPERATOR ↔ ARBITRATOR lách được qua bước trung gian (OPERATOR → INSPECTOR → ARBITRATOR) để tự duyệt đề xuất mình tạo; role cố định thì mỗi tài khoản chỉ từng giữ một vai trò, không cần đồng bộ role sang Keycloak. Bảng `role_change_audit` giữ làm lịch sử.

**Khoá / mở khoá.** Bắt buộc lý do. Khoá = Keycloak `enabled = false` + thu hồi **mọi phiên đang sống** + đánh dấu trong `user_db` + ghi `locked-user:<userId>` vào Redis TTL 5 phút để gateway chặn token còn hạn (api-gateway design §2.2, D162; mở khoá xoá key; ghi Redis lỗi không chặn việc khoá — log `DENYLIST_UNAVAILABLE`); tài khoản bị khoá trả `404` (cùng body như user không tồn tại) ở `getInternalUserInfo` và không còn trong `listEligibleInspectors`. Không tự khoá mình (403); không khoá ADMIN đang hoạt động cuối cùng (409 `LAST_ADMIN_PROTECTED`). Khoá publish `user.staff_account_changed` (`action = LOCKED`) → mọi service giữ việc của người đó xử lý (§13.1). Mở khoá không khôi phục gì đã huỷ / đã giao lại.

**Hạn giấy phép INSPECTOR.** ADMIN tạo tài khoản; **OPERATOR** đối chiếu giấy phép giám định rồi nhập hạn (`authorizationExpiresAt`, cùng luật "giá trị theo giấy thật hoặc `null` tường minh" như §4.2). Chưa nhập hạn → chưa được phân việc. Không kẹt khi thiếu OPERATOR: tài khoản OPERATOR không có hạn, và luôn còn ≥ 1 ADMIN để tạo OPERATOR mới. Báo trước 7 ngày và nhắc 2 ngày trước khi hết hạn cho INSPECTOR và OPERATOR. OPERATOR rút ngắn hạn xuống dưới hạn nộp của một việc đang giao → inspection-service xử lý như khoá.

**Tìm tài khoản.** `searchAccounts` cho bỏ trống `q` khi có lọc `role` (thay cho API danh sách nhân viên riêng). Không có API đặt lại mật khẩu: realm đã bật quên mật khẩu (`resetPasswordAllowed`).

**Không giấu được ADMIN tạo nhân viên ảo.** Một ADMIN có thể tạo 1 OPERATOR + 1 ARBITRATOR ảo bằng email của mình rồi tự đề xuất, tự duyệt. Phase 2 **không chặn** (không bắt 2 ADMIN duyệt), mà làm cho không giấu được: mỗi lần tạo / khoá / mở khoá là một event `user.staff_account_changed` → audit-service ghi vào chuỗi hash (ADMIN không xoá được, được neo OTS) và user-service gửi mail cho **mọi ADMIN khác**. Seed demo có ≥ 2 ADMIN. Known limitation: production nên bắt tạo nhân viên qua 2 ADMIN.

### 13.1 Hệ quả của khoá nhân viên ở service khác

| Service | Việc bị ảnh hưởng | Xử lý |
|---|---|---|
| user-service | bước duyệt tổ chức / ủy quyền do người đó lập, đang chờ OPERATOR thứ 2 | huỷ kèm lý do; OPERATOR khác lập lại |
| reputation-service | đề xuất mở khoá sớm / bỏ cờ rủi ro đang chờ ARBITRATOR | huỷ kèm lý do, ghi `reputation.governance_action_recorded` |
| service giữ yêu cầu gửi lại event tiền | đề xuất của OPERATOR đang chờ ADMIN | huỷ kèm lý do |
| inspection-service | việc giám định Level 1.5 đã giao, chưa nộp kết quả | giao lại ngay cho INSPECTOR khác (trừ người đã từng nhận), hạn nộp tính lại; hết người → dòng chờ + bốc lại mỗi giờ (D49) |

Khoá vì lý do gì cũng xử lý như nhau: hệ thống không biết khoá vì nghỉ việc hay lộ tài khoản, nên chọn phía an toàn (đề xuất lại chỉ tốn vài phút; duyệt nhầm đề xuất của kẻ chiếm tài khoản thì mất tiền). Kết quả giám định đã nộp trước khi khoá vẫn có giá trị (việc làm lúc còn quyền vẫn ràng buộc, §10.3).

## 14. Xác minh số điện thoại và khôi phục tài khoản (mới 03/12/2026 — D141)

Áp cho BUYER/SELLER. Nhân viên không cần: mất tài khoản thì ADMIN khoá và tạo mới (§13).

**Xác minh số điện thoại khi hoàn thiện hồ sơ (bắt buộc).** Bước 2 của §2.3: nhập số điện thoại → OTP 6 số qua SMS (`sendOtpSms`, notification-service) → đúng mã mới nộp hồ sơ được. Không làm trên trang Keycloak (Keycloak không có OTP SMS sẵn). Mỗi số điện thoại gắn **đúng 1** tài khoản (lấy lại tài khoản theo số phải ra đúng một tài khoản). SIM ở VN phải chính chủ theo CCCD nên số điện thoại là kênh định danh thứ hai.

**Hai kênh khoá chéo.** Đổi email cần OTP từ số điện thoại; đổi số điện thoại cần giấy tờ. Kẻ chiếm một kênh không tự đổi được kênh kia. Không có nút đổi số điện thoại trong ứng dụng.

| Tình huống | Luồng |
|---|---|
| Quên mật khẩu | Keycloak (quên mật khẩu qua email) |
| Mất email, còn số điện thoại | OTP qua SMS → khai email mới → OTP tới email mới (`VERIFY_EMAIL`) → cập nhật email trên Keycloak và hồ sơ. Lấy lại ngay. Sau đó báo về email cũ và các thành viên khác của tổ chức |
| Mất cả email lẫn số điện thoại, hoặc đổi số điện thoại | Xác minh email mới và số mới (D182, bên dưới) → yêu cầu khôi phục công khai (không cần đăng nhập) kèm CCCD, thêm ĐKKD nếu là đại diện tổ chức → OPERATOR đối chiếu với hồ sơ đã lưu và **gọi số điện thoại cũ** (D171) → duyệt thì **chờ 2 ngày làm việc**, trong lúc đó tài khoản không ký được. Lúc duyệt, thông báo gửi về email cũ và các thành viên khác của tổ chức; ai bấm "Không phải tôi" → dừng, OPERATOR xem lại. Hết hạn không ai phản đối → cập nhật kênh mới |

**Gọi số cũ thay cho SMS (30/12/2026, D171, sửa D141):** SMS chỉ chở được mã OTP (như D149) nên không gửi thông báo "Không phải tôi" tới số cũ. Trước khi duyệt, OPERATOR gọi số cũ: chủ thật nghe máy và nói không phải mình → từ chối; không ai nghe → vẫn duyệt được, vẫn chờ 2 ngày. Kết quả cuộc gọi ghi vào lý do quyết định.

**Trạng thái yêu cầu (30/12/2026, #876):** `SUBMITTED` → duyệt → `WAITING` (`waitUntil` = +2 ngày làm việc, lịch VN dùng chung `java-business-calendar`; thông báo `REQUESTED` gửi lúc này) → hết hạn → `COMPLETED`. "Không phải tôi" chỉ có ở `WAITING` (link nằm trong thông báo) → `OBJECTED`; OPERATOR xem lại rồi duyệt → `COMPLETED` ngay, không chờ thêm, hoặc từ chối → `REJECTED`. Trong `WAITING` và `OBJECTED`, `InternalUserInfoResponse.recoveryPending = true` (§4.3) và contract-service từ chối ký; không dùng `lockedUntil`, vì đó là khoá uy tín và còn chặn cả offer, tin bán.

**Xác minh liên hệ mới trước khi nhận yêu cầu giấy tờ (01/01/2027, D182):** `startRecoveryContacts` gửi một mã tới email mới và một mã SMS tới số mới; `confirmRecoveryContacts` phải đúng **cả hai** mã thì phiếu (`ticketId`) mới dùng được, một lần, trong 1 giờ, để nộp yêu cầu. Yêu cầu lấy email và số mới từ phiếu, form không nhận hai trường đó nữa, nên không thể nộp liên hệ khác với liên hệ đã xác minh. Chỉ đổi số điện thoại thì vẫn khai lại email đang dùng. Mỗi lần nhập sai trừ một trong 5 lượt, không nói mã nào sai. Hai bước này không báo liên hệ đang thuộc tài khoản khác, vì chưa biết người khai đang khôi phục tài khoản nào (người chỉ đổi số khai lại email của chính mình); báo lúc nộp yêu cầu (D187, bên dưới).

**Giới hạn số mã SMS (01/01/2027, D183):** khôi phục bằng số điện thoại tối đa **5 mã mỗi tài khoản mỗi ngày** (ngày theo lịch VN), vẫn giữ 60 giây giữa hai mã và 5 lượt nhập mỗi mã, tức tối đa 25 lần đoán một ngày. Quá giới hạn vẫn trả 202 như thường và không gửi SMS, để không lộ số nào có tài khoản. Số đếm phải còn nguyên khi mã bị thay, hết hạn hoặc dùng xong. Mã gửi tới số mới (D182): tối đa 5 mã mỗi **số điện thoại** mỗi ngày, quá thì 409 `VERIFICATION_DAILY_LIMIT` (không có gì để lộ: bước này không tra tài khoản). Rate limit theo IP ở gateway là lớp thứ hai, không thay được giới hạn này vì đổi IP rất dễ. Đánh đổi: kẻ phá có thể xin hết 5 mã, chủ thật phải chờ hôm sau hoặc dùng giấy tờ.

**Trả lời trước khi tra số (01/01/2027, D187):** `startPhoneRecovery` chỉ ghi số vừa nhập vào một bảng chờ rồi trả 202, số nào cũng như nhau. Một job `@Scheduled` (mỗi giây) lấy từng dòng ra, lúc đó mới tra tài khoản, kiểm giới hạn và gửi SMS; xử lý xong xoá dòng. Nhờ vậy thời gian trả lời không lộ số nào có tài khoản. Không đẩy việc sang thread khác trong request (D185), không thêm ngoại lệ cho luật đó.

**Khôi phục bằng số điện thoại huỷ yêu cầu giấy tờ đang mở (01/01/2027, D181):** `confirmRecoveryEmail` thành công → mọi yêu cầu `SUBMITTED`, `WAITING`, `OBJECTED` của tài khoản về `REJECTED` trong cùng transaction (`decidedBy` null, `systemCloseReason = RECOVERED_BY_PHONE`), `recoveryPending` về false. Không có luật này thì giấy tờ giả đang chờ sẽ ghi đè liên hệ chủ thật vừa lấy lại. Không dùng `OBJECTED` vì trạng thái đó còn duyệt được.

**Liên hệ mới đang thuộc tài khoản khác (01/01/2027, D187, sửa D182/D183):** "tài khoản khác" là khác tài khoản khớp với `accountEmailOrPhone`; không khớp tài khoản nào thì mọi tài khoản đều là khác.

| Email / số mới | Lúc nộp yêu cầu | Lúc OPERATOR duyệt | Tới hạn chờ |
|---|---|---|---|
| Tài khoản khác **đã xác minh** | 409 `EMAIL_ALREADY_CLAIMED` / `PHONE_ALREADY_CLAIMED`, trước khi lưu file; phiếu không mất. FE: "Email (số điện thoại) này đã có tài khoản, vui lòng dùng email (số) khác" | 409 như lúc nộp | `REJECTED` (`systemCloseReason = CONTACT_TAKEN`), không đổi gì trên hồ sơ và Keycloak; nộp lại với liên hệ khác |
| Email nằm ở tài khoản tự đăng ký **chưa xác minh** | Nhận bình thường, không báo | Duyệt bình thường; riêng duyệt sau phản đối (hoàn tất ngay) → 409 `EMAIL_ALREADY_CLAIMED`, yêu cầu giữ `OBJECTED`, duyệt lại sau | Giữ `WAITING`, lần chạy sau thử lại; job 24 giờ (§2.3) xoá tài khoản kia rồi yêu cầu tự hoàn tất |

- Báo lúc nộp không lộ gì cho người lạ: người nộp đã nhập đúng mã của cả email lẫn số đó (D182), và câu trả lời như nhau dù `accountEmailOrPhone` khớp tài khoản khác hay không khớp tài khoản nào.
- Không bảo người nộp đăng nhập vào tài khoản chưa xác minh kia để xác minh: đó là tài khoản trống, và xác minh xong thì nó giữ luôn email, tài khoản cần khôi phục không nhận được nữa.
- Ai xác minh trước thì sở hữu (§4.4): tài khoản kia xác minh trước khi yêu cầu hoàn tất → xử lý theo dòng "đã xác minh".
- Chỉ chờ khi job 24 giờ sẽ xoá tài khoản kia. Email nằm ở login mà job không xoá (nhân viên, seed) → xử lý theo dòng "đã xác minh".

**Báo kết quả cho người nộp giấy tờ (01/01/2027, D184):** người nộp không đăng nhập được nên không có chỗ xem kết quả. Yêu cầu về `COMPLETED` hoặc `REJECTED` → mail tới **email mới đã xác minh** ở bước D182 (`notification.account_recovery_result_requested`), ghi outbox cùng transaction. `COMPLETED`: đặt mật khẩu mới bằng "quên mật khẩu". `REJECTED` (OPERATOR từ chối hoặc `CONTACT_TAKEN`): nói cách nộp lại, **không** nêu lý do, để kẻ giả mạo không biết chỗ cần sửa; nội dung như nhau dù có khớp tài khoản hay không. Bị huỷ vì chủ khôi phục bằng số điện thoại (`RECOVERED_BY_PHONE`) → không gửi.

**Mật khẩu và phiên cũ (01/01/2027, D183):** khôi phục xong, cả hai đường, xoá mật khẩu cũ trên Keycloak và đăng xuất mọi phiên; chủ tài khoản đặt mật khẩu mới bằng "quên mật khẩu" qua email mới. Chỉ đăng xuất là không đủ: kẻ biết mật khẩu cũ đăng nhập lại được ngay. Không dùng `UPDATE_PASSWORD`, vì ai cầm mật khẩu cũ cũng tự đặt được mật khẩu mới. Thứ tự trên Keycloak: xoá mật khẩu → đăng xuất → đổi email; lỗi giữa chừng thì transaction rollback và làm lại được. Access token đã phát vẫn dùng được tới khi hết hạn.

**OPERATOR xem yêu cầu (01/01/2027, #876):** `getAccountRecoveryRequest` trả thông tin đã khai, số cũ cần gọi, liên hệ mới, trạng thái quét file và các quyết định trước; `downloadAccountRecoveryDocument` trả file. Hồ sơ đã lưu để đối chiếu đọc qua `GET /{userId}`. Cả hai ghi `kyc_read_audit` trước khi trả dữ liệu; không ghi được → 503, không trả gì. `listAccountRecoveryRequests` không chứa dữ liệu cá nhân nên không ghi.

Vì sao chờ 2 ngày và báo về kênh cũ: chủ thật mất cả hai kênh thì không ai đọc thông báo, chỉ chậm 2 ngày; kẻ giả mạo nộp CCCD giả thì chủ thật vẫn đang cầm email / điện thoại, thấy thông báo hoặc nghe cuộc gọi và chặn được. 2 ngày làm việc cùng cỡ cửa sổ phản đối GB-50.

Tài khoản giữ nguyên `userId` / Keycloak `sub`: hợp đồng, chữ ký, lịch sử không đổi. Không đóng băng tiền khi có yêu cầu khôi phục — hậu quả tiền chỉ đi qua quyết định quy lỗi.

**Known limitation:** kẻ gian làm lại SIM bằng CCCD giả ở nhà mạng (chiếm SIM). Lưới đỡ: lấy lại qua số điện thoại xong luôn báo về email cũ và thành viên tổ chức.
