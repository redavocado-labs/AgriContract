---
name: notification-service-phase2-design
description: "Notification-service Phase 2 — event-to-template routing, OTP delivery, email anchor, retry/DLQ và idempotency theo recipient."
status: PARTLY IMPLEMENTED — §2.2 OTP endpoint (#114), §3.1/§6 V2 dedup (#115), §8 provider id + sent time và command `notification.contract_anchor_requested` đã code; các command còn lại của §4 chưa. §11 thông báo trong app + realtime (D147, 04/12/2026) chưa code.
metadata:
  type: design
  phase: 2
  extends: "notification-service Phase 1 (NestJS, `backend/notification-service/`, sau cutover M5 #230); AgriContract Architecture v2 §3.12; SDS Phần 5 §3"
  related: "signature-phase2-design.md §4.1/§6; hash-chain-phase2-design.md §4-5; milestone-escrow-phase2-design.md §7; contract-document-consent-phase2-design.md §5-7"
---

## 1. Bối cảnh & Scope

Phase 1 đã có email adapter, `NotificationLog`, RabbitMQ listeners, retry/DLQ và dedup `(eventId, userId)`. Phase 2 tăng vai trò từ email giao dịch đơn giản thành ba nhóm có sức nặng khác nhau:

1. **Transactional:** KYC, contract, milestone, escrow/dispute.
2. **Security:** OTP ký, emergency lock/unlock, key fingerprint.
3. **Evidence:** snapshot + hash, OTS proof, weekly digest và integrity-failure alert.

Notification-service không quyết định nghiệp vụ, không tính hash, không xác minh OTP và không phán quyết ai là recipient. Publisher gửi payload đã tính xong cùng email người nhận; notification chỉ validate, render, gửi và ghi log.

**Convention deadline/authority (23/07/2026):** email là kênh notification authoritative của Phase 2. Deadline luôn chạy từ business-event/system timestamp do owner service ghi nhận, theo UTC/ICT convention của `milestone-escrow-phase2-design.md` §1.1; thời điểm recipient mở/đọc email không bắt đầu, dừng hay gia hạn window. ~~Độ trễ nhận biết do không có realtime channel được chấp nhận có chủ đích.~~ **Sửa 04/12/2026 (D147):** Phase 2 có thêm thông báo trong app + đẩy realtime (§11), nhưng email **vẫn là kênh authoritative**; thông báo trong app chỉ giúp thấy sớm, không tạo, dừng hay gia hạn deadline nào.

## 2. Ingress & Trust Boundary

### 2.1 RabbitMQ notification commands — đường mặc định

Mọi notification không cần caller biết kết quả gửi ngay lập tức đi qua routing key `notification.*_requested`. Owner service tạo command đã có recipient/template data; không ép các domain event vốn phục vụ tiền/analytics phải phình payload vì email. Envelope canonical là schema executable `contracts/events/notification-commands.yaml`; recipients nằm **trong command payload**, không nằm top-level:

```json
{
  "eventId": "uuid",
  "eventType": "notification.milestone_anchor_requested",
  "eventVersion": 1,
  "occurredAt": "2026-07-16T10:00:00Z",
  "producer": "audit-service",
  "aggregateId": "contract-or-milestone-id",
  "correlationId": "uuid",
  "causationId": null,
  "payload": {
    "contractId": "uuid",
    "milestoneId": "uuid",
    "recipients": [{"userId": "uuid", "email": "seller@example.test", "role": "SELLER"}],
    "recordHash": "64-char-sha256-hex",
    "otsProof": "base64",
    "settlementSummary": {}
  }
}
```

- `eventVersion`, `producer`, `aggregateId`, `correlationId` là required; `causationId` là nullable nhưng nếu gửi thì phải đúng schema.
- Email nằm trong `payload.recipients` như routing data nội bộ, theo mô hình Phase 1 đã chốt.
- Owner service lấy email từ user-service hoặc local profile trước khi publish; notification-service không Feign ngược.
- Một event có thể có nhiều recipients; mỗi recipient được dedup/gửi độc lập.

### 2.2 Internal synchronous API — chỉ cho OTP

`POST /internal/v1/notifications/otp-email` chỉ nhận service-to-service call từ contract-service:

```json
{
  "requestId": "otpId",
  "recipientUserId": "uuid",
  "recipientEmail": "...",
  "contractId": "uuid",
  "otpCode": "123456",
  "signedContentHash": "sha256-hex",
  "expiresAt": "...",
  "purpose": "SIGN_CONTRACT"
}
```

- `purpose` (thêm 08/11/2026, D42): `SIGN_CONTRACT` (mặc định khi thiếu) hoặc `CANCEL_ACTIVATION` — chọn template email (mã ký hợp đồng / mã xác nhận yêu cầu huỷ hợp đồng chưa kích hoạt). Thêm 19/11/2026 (D57): `CONCEDE_DISPUTE` (mã xác nhận nhận phần bên kia trong tranh chấp milestone) và `SETTLE_DISPUTE` (mã xác nhận đề xuất/đồng ý con số thoả thuận); cả hai là purpose của hợp đồng nên bắt buộc `contractId` + `signedContentHash` như `SIGN_CONTRACT`. Dedup và lưu log như nhau; `notification_type` theo purpose.

- API trả `200 OK` chỉ khi mail provider đã nhận request gửi; lỗi provider trả 5xx để contract-service không nói sai “OTP đã gửi”.
- Idempotent theo `requestId`: `SENT` → `200` không gửi lại; `FAILED` → gửi lại theo retry của caller; claim còn hiệu lực → `503` (xem §5).
- Không route endpoint này qua API Gateway.
- Notification không lưu/ghi log plaintext OTP; body được render trong memory. Log chỉ giữ `requestId`, template, recipient, status và hash/reference an toàn.
- Contract-service vẫn sở hữu OTP hash, attempt count, expiry và verify logic.

### 2.3 Cổng SMS — OTP số điện thoại và thông báo khôi phục (mới 03/12/2026, D141)

`POST /internal/v1/notifications/otp-sms` (`sendOtpSms`) — cùng luật như OTP email §2.2 (service-to-service, idempotent theo `requestId`, `200` chỉ khi provider đã nhận, 5xx khi provider lỗi, không log plaintext OTP), caller là user-service:

```json
{ "requestId": "otpId", "recipientUserId": "uuid", "recipientPhone": "84912345678", "otpCode": "123456", "expiresAt": "...", "purpose": "VERIFY_PHONE" }
```

`purpose`: `VERIFY_PHONE` (xác minh khi hoàn thiện hồ sơ, hoặc số mới trong yêu cầu khôi phục bằng giấy tờ, D182; khi đó chưa có tài khoản nên `recipientUserId` là `ticketId`, OTP email `VERIFY_EMAIL` cũng vậy) | `RECOVER_ACCOUNT` (mất email, lấy lại qua số điện thoại) — user-service §14. Số điện thoại dạng quốc tế không dấu `+`.

Gửi qua **cổng SMS** (port trong application, adapter ở infrastructure) — 2 adapter chọn bằng config:

| Adapter | Khi nào | Cách gửi |
|---|---|---|
| `mailhog` (mặc định) | dev, CI, tập dượt, `demo/reset.sh` | mail tới `<số điện thoại>@sms.local` qua SMTP MailHog, tiêu đề `SMS` — demo mở MailHog thấy cả mail lẫn SMS |
| `mocean` | bật bằng config ngày demo | `POST https://rest.moceanapi.com/rest/2/sms`, header `Authorization: Bearer <token>`, body **form-urlencoded** (`mocean-to`, `mocean-text`, `mocean-from`, `mocean-resp-format=json`; multipart bị báo thiếu tham số); thành công = `status: 0` + `msgid`. Chỉ số trong `notification.sms.realNumbers` đi qua Mocean, số khác vẫn vào MailHog — seed có nhiều số giả, bật Mocean không lọc là đốt hết credit dùng thử |

Mocean dùng tên gửi đã đăng ký của họ nên **nội dung bị thay bằng mẫu cố định của họ, chỉ giữ mã** (thử 03/12: "MOSMS - Your verification code is 126750"); ở VN tin brandname phải khớp mẫu đã duyệt với nhà mạng. Vì vậy SMS chỉ dùng cho OTP; thông báo khôi phục đi email (và SMS chỉ khi adapter là MailHog). Production: SMS brandname riêng (`AgriContract`) hoặc Zalo ZNS với mẫu đã duyệt. Đã loại: Twilio dùng thử (VN chặn tên gửi chưa đăng ký từ 08/2025), Telegram (bị yêu cầu chặn ở VN năm 2025), WhatsApp (người dùng VN ít dùng).

## 3. Domain Model

### 3.1 `NotificationLog`

| Field | Loại | Ghi chú |
|---|---|---|
| `notificationId` | UUID | Identity nội bộ |
| `eventId` | VARCHAR | Rabbit eventId hoặc OTP requestId |
| `eventType` | VARCHAR | Routing/audit |
| `notificationType` | VARCHAR | Template semantic, không đồng nhất bắt buộc với eventType |
| `recipientUserId` | VARCHAR nullable | Có thể null cho Software Buyer distribution list |
| `recipientEmail` | VARCHAR | Destination |
| `channel` | `EMAIL` | Phase 2 golden flow chỉ bắt buộc email |
| `templateVersion` | VARCHAR | Bằng chứng email nào đã được render |
| `status` | `PENDING \| SENT \| FAILED \| SKIPPED_BY_PREFERENCE` | State machine; `SKIPPED_BY_PREFERENCE` mới 04/12/2026 (D147, §11.4): mail thuộc nhóm user đã tắt, không gửi, không retry |
| `retryCount` | INT | Tối đa 3 cho async flow |
| `providerMessageId` | VARCHAR nullable | Đối soát provider |
| `failureReason` | TEXT nullable | Không chứa secret/OTP |
| `sentAt` | TIMESTAMP nullable | Provider accepted time |

Unique key: `(event_id, recipient_email, notification_type)`. Key cũ `(event_id, user_id)` không đủ vì một event có thể gửi nhiều loại mail cho cùng người hoặc nhiều người không có platform userId.

### 3.2 Template

Template được version trong code/resources để review cùng source; DB chỉ lưu `templateVersion` đã dùng. Không cho Admin sửa nội dung evidence/security template runtime vì sẽ làm mất khả năng tái hiện bằng chứng.

### 3.3 Attachment cho evidence mail (cập nhật 06/10/2026)

2 luồng evidence cần nhiều hơn text thuần, trước đây chưa chốt:

- `notification.milestone_anchor_requested` — email quyết toán **đính file `.ots`** làm attachment: proof là binary, publisher (audit-service) truyền base64 trong payload (`otsProof`), notification decode và attach, tên file `{contractId}-{milestoneId}.ots`.
- `notification.contract_anchor_requested` — chỉ dùng cho compatibility nếu cần gửi structured snapshot cũ; không còn là final-document command.
- `notification.contract_document_ready_requested` — phát sau `contract.document_generated`, đính `FINAL_SIGNED_CONTRACT` PDF lấy qua trusted file reference và render trong body các giá trị `sourceContentHash`, `documentFileHash`, template code/version. Đây là email final canonical của Phase 2.

`NotificationLog` không lưu attachment bytes — chỉ lưu size + SHA-256 của attachment trong metadata để đối soát; bytes tái hiện được từ nguồn (audit-service giữ proof trong `audit_anchor.proof` — hash-chain §3, sửa 18/07/2026).

## 4. Notification Command → Template → Recipient Matrix

| Routing key / publisher | Recipient | Notification/payload bắt buộc |
|---|---|---|
| `notification.user_kyc_result_requested` / user-service | User tương ứng | Kết quả KYC, reason nếu reject |
| `notification.user_lock_changed_requested` / user-service | User bị tác động | LOCKED/UNLOCKED, thời hạn/lý do |
| `notification.contract_anchor_requested` / contract-service | Buyer + Seller | Snapshot `ContractTerms` + `signedContentHash` + contractId |
| `notification.contract_document_ready_requested` / contract-service | Buyer + Seller | `documentId`, contractId, trusted `fileId`, `sourceContentHash`, `documentFileHash`, template code/version; chỉ gửi khi document READY; **chân mail ghi dấu vân tay chứng thư ký PDF của sàn** (`signingCertificateFingerprint`, D141) để người nhận so với chữ ký trong file |
| `notification.contract_terminated_requested` / contract-service (**SỬA 19/07/2026 — thay `contract_cancelled_requested`**) | Buyer + Seller | Canonical lifecycle fields (`contractId`, `terminationType`, `requestedBy`, nullable attribution/reason/decision/case fields, affected milestones and replacement pointers) plus `remedyLegs` and `payload.recipients`. Template PHẢI phân biệt: mutual/replacement/FM/technical (không ai vi phạm — giọng trung tính) vs breach (nêu bên vi phạm theo attribution). KHÔNG dùng chữ "huỷ do X" khi X chỉ là requestedBy. **`WITHDRAW_OFFER` (D43, 10/11/2026):** chỉ gửi **bên kia** (bên rút không nhận), `remedyLegs` rỗng; nội dung: ai rút, không ai bị phạt, lượng hàng đã giữ trả về listing, hợp đồng không ký được nữa. **`notificationType` (D167, 23/12/2026):** mỗi `terminationType` một loại riêng, cả 6 đều lên chuông (§11.2) và luôn gửi mail (§11.4) |
| `notification.mutual_termination_proposed_requested` / contract-service (**mới 29/11/2026, D105**) | Bên kia (không phải bên đề nghị) | Một bên đề nghị chấm dứt theo thoả thuận (milestone-escrow §6.5): `contractId`, `proposedBy`, `proposedAt`, `expiresAt` (3 ngày làm việc), `proposalNumber` (lượt thứ mấy trong 3 lượt của bên đề nghị), `payload.recipients`. Nội dung: ai đề nghị, hạn xác nhận, xác nhận thì cọc về chủ + tiền đợt chưa giao hoàn buyer, không ai bị phạt; không xác nhận trong hạn = từ chối. 1 lần mỗi đề nghị mới. Mẫu `contract_terminated_requested` cho `MUTUAL_TERMINATION`/`TERMINATION_FOR_BREACH` cũng cần có (hiện chỉ có `WITHDRAW_OFFER`) |
| `notification.breach_notice_requested` / contract-service (**mới 19/07/2026**) | Bên bị cáo buộc + bên cáo buộc | `breachCaseId`, `breachReasonCode`, severity, evidence refs — thông báo `BreachCase` mở (milestone-escrow §6.4); là notice chính thức có timestamp, đầu chuỗi bằng chứng wrongful-termination |
| `notification.remedy_finalized_requested` / contract-service (**mới 19/07/2026; quality sync 23/07/2026**) | Buyer + Seller | Canonical remedy fields gồm `remedyDecisionId`, `attributionDecisionId`, nullable `breachCaseId`, `contractId`, `buyerId`, `sellerId`, `affectedMilestoneIds[]`, nullable final attribution/reason, nullable `qualityDisposition`, eligibility flags và exact `remedyLegs`; quality resolution bắt buộc disposition non-null và template hiển thị nó cùng final attribution, không suy blame từ `requestedBy`/`flaggedBy`; command chỉ bổ sung `payload.recipients` cho routing |
| `notification.milestone_funding_status_requested` / contract-service (**mới 19/07/2026**) | Buyer (nhắc nạp) / Seller (báo tạm dừng đồng hồ) / cả 2 + Operator khi FUNDING_FAILED | statusType: `FUNDING_REMINDER` \| `FUNDING_FAILED` \| `FUNDING_CURE_DEADLINE` (mail actionable có deadline `fundingCureWindowDays`) — milestone-escrow §6b |
| `notification.milestone_status_requested` / contract-service | Buyer/Seller + Operator/Arbitrator theo status (FM claim, flag cần quyết định → Arbitrator) | weighed, confirmed, flagged, force-majeure, penalty hoặc provisional Level 2 |
| `notification.milestone_anchor_requested` / audit-service | Buyer + Seller | Quyết toán + `recordHash` + `.ots` proof; chỉ publish sau khi audit record/OTS sẵn sàng |
| `notification.level2_commission_requested` / inspection-service | Org + Buyer + Seller | commissionId, org, intake address, contract context |
| `notification.audit_digest_requested` / audit-service | Software Buyer contacts | Weekly digest, chỉ sau WEEKLY_VERIFY_OK |
| `notification.audit_failure_requested` / audit-service | Admin + **nhiều** Software Buyer contacts song song | Vị trí lỗi/anchored hash; không qua Admin approval |
| `notification.verifier_key_anchor_requested` / bank-service | External Verifier contacts | Public-key fingerprint |
| `notification.security_lock_changed_requested` / bank-service | Admin + External Verifier | LOCKED/UNLOCKED, reason/timestamp; không fan-out buyer/seller |
| `notification.contract_activation_failed_requested` / contract-service (**mới 17/07/2026**) | Buyer + Seller + Operator | Hợp đồng đã ký nhưng khoá cọc fail sau retry (milestone-escrow §3.1) — không penalty, nêu bước tiếp theo (Operator retry khi đã sửa lỗi / 2 bên yêu cầu huỷ, mốc `oneSidedCancelAllowedFrom` — D42) |
| `notification.activation_cancel_requested` / contract-service (**mới 08/11/2026, D42**) | Bên kia + Operator | Một bên đã yêu cầu huỷ hợp đồng khoá cọc thất bại; nêu mốc từ đó yêu cầu 1 bên là đủ, để bên kia im lặng là lựa chọn có thông tin |
| `notification.level1_5_assignment_waiting_requested` / inspection-service (**mới 13/11/2026, D49**) | Operator only (`notification.operatorEmail`; command không mang recipients) | Yêu cầu giám định Level 1.5 chưa giao được vì hết inspector: `contractId`, `milestoneId`, `reason` (`NO_ELIGIBLE`/`ALL_EXCLUDED`), `waitingSince`, `stage` (`WAITING_STARTED`/`STILL_WAITING`/`ASSIGNED`/`CANCELLED` — `CANCELLED` thêm 19/11/2026, D57: yêu cầu bị huỷ vì tranh chấp kết thúc trong lúc còn chờ); mỗi `stage` 1 template; không tên/email inspector (inspection design §2.5) |
| `notification.level1_5_inspector_assignment_requested` / inspection-service (**mới 19/11/2026, D57**) | Inspector được giao (`recipients` 1 phần tử, role `INSPECTOR`) | `stage = ASSIGNED`: được giao ca giám định Level 1.5, kèm `reportDueAt` và `freeCancelUntil` ("ca có thể bị huỷ tới mốc này, chưa đi kiểm trước đó"); `stage = CANCELLED`: ca bị huỷ vì tranh chấp đã kết thúc, không cần đi kiểm/nộp report. Payload `contractId`, `milestoneId`, `commissionId`, `reportDueAt`, `freeCancelUntil`, `stage`; mỗi `stage` 1 template (inspection design §2.5) |
| `notification.escrow_leg_alert_requested` / escrow-service (**mới 21/11/2026, D68**) | Operator only (`notification.operatorEmail`; command không mang recipients) | Leg cọc chờ bank quá ngưỡng hoặc trả cọc hết lượt gửi lại (milestone-escrow §3.1b): `contractId`, `legId`, `legKind`, `party`, `legStatus`, `amount`, `bankCommandEventId` (mã để grep log bank), `since`, `stage` (`STUCK`/`RESOLVED`/`RETURN_EXHAUSTED`); mỗi `stage` 1 template |
| `notification.escrow_remedy_leg_alert_requested` / escrow-service (**mới 24/11/2026, D93**) | Operator only (`notification.operatorEmail`) | Lệnh tiền của `remedy.finalized` bị bank từ chối, hết lượt gửi lại (milestone-escrow §6.8): `contractId`, `remedyDecisionId`, `remedyLegId`, `party` (bên nhận), `amount`, `bankCommandEventId`, `since`; 1 lần mỗi leg; Operator sửa nguyên nhân rồi bấm gửi lại lệnh trả tiền |
| `notification.escrow_remedy_rejected_requested` / escrow-service (**mới 24/11/2026, D93**) | Operator only (`notification.operatorEmail`) | Escrow từ chối cả quyết định tiền vì tổng lệnh vượt số đang khoá (lỗi tính toán/dữ liệu, milestone-escrow §6.8): `contractId`, `remedyDecisionId`, `reason`, `rejectedAt`; 1 lần mỗi quyết định, không có nút sửa trên platform |
| `notification.staff_account_changed_requested` / user-service (**mới 03/12/2026, D141**) | Mọi ADMIN **trừ** người thao tác (`recipients` do user-service lập) | `action` `CREATED \| LOCKED \| UNLOCKED`, tài khoản bị tác động, role, lý do, người thao tác, thời điểm — để ADMIN khác thấy ngay việc tạo / khoá nhân viên (user-service §13) |
| `notification.inspector_licence_reminder_requested` / user-service (**mới 03/12/2026, D141**) | INSPECTOR + OPERATOR | `stage` `DAYS_7 \| DAYS_2`, hạn giấy phép — báo trước để không hết người giám định |
| `notification.account_recovery_notice_requested` / user-service (**mới 03/12/2026, D141**) | Email cũ của tài khoản + thành viên khác của tổ chức | `stage` `REQUESTED \| STOPPED \| COMPLETED \| RECOVERED_BY_PHONE`; `REQUESTED` có link "Không phải tôi" và hạn 2 ngày làm việc (user-service §14) |
| `notification.account_recovery_result_requested` / user-service (**mới 01/01/2027, D184**) | Email mới mà người nộp yêu cầu giấy tờ đã xác minh (`recipientEmail`; không có `userId`) | `requestId`, `result` `COMPLETED \| REJECTED`. `notificationType` = `ACCOUNT_RECOVERY_RESULT`. `COMPLETED`: đặt mật khẩu mới bằng "quên mật khẩu"; `REJECTED`: cách nộp lại, không nêu lý do. Chỉ email, không lên chuông (user-service §14) |
| `notification.contract_offer_received_requested` / contract-service (**mới 04/12/2026, D147**) | Bên kia (không phải bên vừa gửi/sửa) | `contractId`, `reason` (`NEW_OFFER` khi buyer gửi đề nghị, `TERMS_REVISED` khi một bên lưu điều khoản mới), `changedBy`, `changedAt`, `signedContentHash` mới. `notificationType` = `CONTRACT_OFFER_RECEIVED` / `CONTRACT_TERMS_REVISED`. `TERMS_REVISED` nói rõ: chữ ký/OTP đang chờ trên bản cũ không dùng được nữa, xem lại điều khoản trước khi ký |
| `notification.contract_signature_recorded_requested` / contract-service (**mới 04/12/2026, D147**) | Bên **chưa** ký | Chỉ gửi khi chữ ký vừa ghi là chữ ký **thứ nhất** (chữ ký thứ hai đã có `contract_anchor_requested`): `contractId`, `signedBy` (`BUYER`/`SELLER`), `signedAt`, `signedContentHash`. `notificationType` = `CONTRACT_SIGNATURE_RECORDED`. Nội dung: đối tác đã ký, đang chờ bạn ký đúng bản có mã vân tay này |
| `notification.contract_activated_requested` / contract-service (**mới 04/12/2026, D147**) | Buyer + Seller | Khi hợp đồng sang `ACTIVE` (sau `escrow.deposit_locked`): `contractId`, `activatedAt`, `firstMilestoneId` (nullable). `notificationType` = `CONTRACT_ACTIVATED`. Nội dung: cọc đã khoá, hợp đồng có hiệu lực, đợt đầu giao trước ngày nào |
| `notification.reconciliation_mismatch_requested` / bank-service (**mới 18/07/2026**) | Admin only | Ledger lệch số với audit record đã anchor (bank §5b.1) — vị trí lệch (contractId/milestoneId, chênh lệch); không fan-out buyer/seller, không auto-fix |
| `notification.listing_moderation_requested` / product-service (**mới 20/12/2026, D158; lên chuông 22/12/2026, D161**) | Seller chủ listing (`payload.recipients`) | OPERATOR tạm ngưng (`SUSPENDED`) hoặc bỏ tạm ngưng (`UNSUSPENDED`) listing: `listingId`, `productName`, `action`, `reason`. `notificationType = LISTING_MODERATION` cho cả hai action (dedup `eventId + recipientEmail + LISTING_MODERATION`), mỗi action 1 câu chữ. **Lên chuông** (§11.2). Không cho tắt mail: thông báo hành động xử lý của sàn |

Các domain event (`contract.signed`, `milestone.settled`...) vẫn giữ payload nghiệp vụ canonical ở owner design. Owner/audit consumer publish notification command tương ứng; notification-service không subscribe trực tiếp domain event nếu payload đó không đủ template/recipient. `contract.delivered` là dead event Phase 1 và phải xoá listener/template.

Buyer/seller chỉ được báo tampering sau khi Admin khoanh vùng đúng contract bị ảnh hưởng; flow này là notification command riêng có người xác nhận nội dung, không tự fan-out từ global verify failure.

**Làm rõ template `notification.milestone_status_requested` (17/07/2026):** payload có field `statusType`; mỗi `statusType` map 1 `notificationType`/template version riêng để dedup key hoạt động đúng. Ngoài các trạng thái đã liệt kê, 2 template bắt buộc dễ sót khi implement: `LEVEL2_OPTOUT_REQUESTED` — hỏi buyer chọn mức release provisional, **mail actionable có deadline `disputeOptOutWindowDays`** (milestone-escrow §3.2 Bước 0, buyer im lặng → default sàn); và `BUYER_RECEIVE_REMINDER` — nhắc buyer cân nhận hàng khi hết `buyerReceiveWindowDays` (milestone-escrow §3.2).

**Cập nhật (08/11/2026, `notification.contract_anchor_requested` đã implement):** command đầu tiên của §2.1 được consume. Queue `notification-svc.notification.contract_anchor_requested` trên exchange `agricontract.contracts`, DLX `notification-svc.contracts.dlx` — đúng tên contract-service đã declare trước (`ConsumerQueuesDeclaredAhead`, vì outbox của nó publish `mandatory=true` nên sẽ stall nếu không có queue nhận). `notificationType = CONTRACT_ANCHOR`, `templateVersion = contract-anchor/v1`; mỗi entry của `payload.recipients` là một email và một row riêng, `recipient_user_id` lấy `recipients[].userId` (contract cho phép `null`). Body render **nguyên** `contractTermsSnapshot` dưới dạng canonical JSON kèm `signedContentHash`: contract khai báo snapshot là object không có field bắt buộc nào, nên template không đọc field nào ra khỏi nó — và đây là mail bằng chứng, không phải final document (final document vẫn là `contract_document_ready_requested`, §3.3). Envelope của command bị check nghiêm hơn `event-envelope.yaml` theo đúng `commandEnvelope`: `correlationId` bắt buộc, không cho `subject`, `producer`/`eventType` phải khớp `const`; sai thì đi DLQ ngay và log chỉ nêu tên field (và `recipients[i]`), không nêu địa chỉ.

**Bổ sung 02/12/2026 (D132):** 2 command mới từ user-service — `notification.organization_authority_notice_requested` (gửi cả người đại diện theo pháp luật **chưa có tài khoản** qua **email** người nộp khai — không nhận SĐT, D149 09/12/2026: cấp quyền, ủy quyền sắp hết hạn 7 ngày/2 ngày, hết hạn, hợp đồng ký nhân danh công ty, tổ chức không còn người ký, gỡ thành viên; thư cho người đại diện kèm link "Không phải tôi ủy quyền / Thu hồi ngay") và `notification.organization_invitation_requested` (lời mời thành viên, hạn 7 ngày). Chưa có template — Hưng làm cùng conversation-service.

**Bổ sung 02/12/2026 (D139):** offer tự hết hạn đi đường `WITHDRAW_OFFER` với `requestedBy = SYSTEM`; contract-service gửi `notification.contract_terminated_requested` cho **cả hai bên**, khi `requestedBy = SYSTEM` mẫu mail ghi đề nghị đã quá thời hạn hiệu lực mà chưa đủ chữ ký của hai bên, không ghi số ngày (sửa 23/12/2026: bên mua chọn được 1–5 ngày và command không mang số này).

## 5. Processing, Retry & Idempotency

```text
receive → validate → reserve unique key/PENDING → render → provider send
                                                ├─ accepted → SENT
                                                └─ temporary failure → retry (3 lần) → DLQ/FAILED
```

- Insert/reserve unique key trước khi gửi để hai consumer không gửi song song cùng mail.
- Duplicate khi row `SENT` → ack/skip. Row `PENDING/FAILED` chỉ retry theo policy, không tạo row mới.
- Retry async tối đa 3 lần với exponential backoff; permanent validation error đi DLQ ngay.
- OTP synchronous không retry nền sau khi đã trả lỗi cho caller, tránh caller tạo OTP mới trong khi OTP cũ bất ngờ được gửi muộn. Caller có thể retry cùng `requestId`: `SENT` → `200` không gửi lại; `FAILED` → gửi lại theo retry của caller (caller chủ động yêu cầu, không phải gửi muộn nền); claim `PENDING` còn hiệu lực → `503` ngay.
- Final document dedup theo semantic key `(documentId, recipientEmail, CONTRACT_FINAL_PDF)`; redelivery event/command không được gửi hai bản final cho cùng recipient.
- DLQ security/evidence tạo operational alert; không silently discard.

## 6. Database Migration

Migration Phase 2 thay unique key và bổ sung metadata:

```sql
ALTER TABLE notification_logs
  ADD COLUMN event_type VARCHAR(100) NOT NULL DEFAULT 'LEGACY_P1',
  ADD COLUMN notification_type VARCHAR(100) NOT NULL DEFAULT 'LEGACY_P1',
  ADD COLUMN recipient_email VARCHAR(255) NOT NULL DEFAULT '',
  ADD COLUMN template_version VARCHAR(50) NOT NULL DEFAULT 'p1-unknown',
  ADD COLUMN provider_message_id VARCHAR(255) NULL,
  ADD COLUMN failure_reason TEXT NULL,
  ADD COLUMN sent_at DATETIME(6) NULL;

-- Backfill TRƯỚC khi đổi unique key — bắt buộc, không phải tuỳ chọn: các row Phase 1
-- cùng event_id (key cũ phân biệt bằng user_id, key mới bằng recipient_email) sẽ va nhau
-- ngay lúc CREATE UNIQUE INDEX nếu recipient_email còn sentinel '' giống nhau:
UPDATE notification_logs SET recipient_email = CONCAT('legacy:', user_id)
  WHERE recipient_email = '';

ALTER TABLE notification_logs DROP INDEX uq_event_user;
CREATE UNIQUE INDEX uq_event_recipient_type
  ON notification_logs(event_id, recipient_email, notification_type);
```

Khi migrate, cột Phase 1 `user_id` đổi semantics thành `recipient_user_id` hoặc được giữ tạm rồi backfill; migration implementation phải không làm mất log cũ. **Bổ sung (17/07/2026):** cột `NOT NULL` mới mang `DEFAULT` sentinel (`LEGACY_P1`/`''`/`p1-unknown`) để `ALTER` chạy được trên bảng có data mà không phụ thuộc SQL mode; `recipient_email` backfill `legacy:{user_id}` **trước** khi tạo unique index mới (tránh va chạm các row cùng `event_id`). Log cũ là read-only audit — `notification_type = 'LEGACY_P1'` không trùng với type mới nên không tham gia dedup của Phase 2.

**Lưu ý (05/11/2026):** dù tên là `user_id`, Phase 1 (Java và NestJS) thực tế lưu **email người nhận** vào cột này, không phải platform userId; row OTP của §2.2 cũng vậy (`event_id = requestId`, `user_id = recipientEmail`). Vì thế backfill có dạng `legacy:alice@…`. Platform userId (`recipients[].userId`, `recipientUserId`) chỉ được lưu khi V2 thêm cột riêng; việc giữ hay đổi tên `user_id` chờ owner chốt.

**Cập nhật (08/11/2026, V2 của #115 đã implement):** V2 ghi `recipient_user_id` ngay cho row OTP của §2.2 (lấy từ `OtpEmailRequest.recipientUserId`); 9 event Phase 1 để `NULL` vì payload của chúng chỉ có email. Cột là `VARCHAR(255)` (khớp giới hạn 1–255 ký tự mà validator của `recipientUserId` nhận) và `recipient_email` là `VARCHAR(320)` thay vì 255 (backfill ghi `legacy:` + `user_id` tối đa 255, không được truncate). `template_version` cũng được ghi cho **mọi** row mới: mỗi `NotificationKind` khai báo version của nó (`otp-email/v1` cho OTP, `contract-signed/p1`… cho Phase 1), nên sau V2 giá trị `p1-unknown` chỉ còn nghĩa "row ghi trước V2". `user_id` giữ nguyên, việc rename/drop vẫn chờ owner chốt (sẽ là V3).

**Cập nhật (08/11/2026, `provider_message_id` đã ghi):** mọi email — kể cả email OTP của §2.2 — ghi
`provider_message_id` cùng `sent_at`: id mail server trả về khi nhận message (với SMTP là Message-ID). Đây là bằng
chứng theo §8 và là đường để đối soát bounce (§9: bounce quote lại Message-ID của mail nó trả lời), **không phải
key**: điều kiện duy nhất để row thành `SENT` là provider đã nhận mail, nên provider không trả id thì cột để `NULL`
và không có gì fail. Id dài hơn `VARCHAR(255)` cũng ghi `NULL` chứ không truncate và không để `UPDATE` fail — lúc
markSent chạy thì email đã gửi rồi, một `UPDATE` bị server từ chối (ER_DATA_TOO_LONG ở strict mode) sẽ để row
`PENDING` và gửi lại chính email đó sau khi hết claim lease; id bị cắt thì không match bounce nào mà trông như
match được. Retake (row `FAILED` hoặc `PENDING` quá hạn) xoá cột, nên mỗi row `PENDING` chỉ mô tả lần gửi đang chạy.

## 7. Configuration

| Config | Default | Ghi chú |
|---|---:|---|
| `notification.retry.maxAttempts` | 3 | Async events |
| `notification.retry.initialDelaySeconds` | 5 | Exponential backoff |
| `notification.sms.adapter` | `mailhog` | `mailhog` \| `mocean` (§2.3) |
| `notification.sms.realNumbers` | rỗng | Danh sách số đi qua Mocean khi adapter = `mocean`; số khác vẫn vào MailHog |
| `MOCEAN_API_TOKEN` | secret | Chỉ từ env; không commit, không trong image |
| `notification.operatorEmail` (`OPERATOR_EMAIL`) | deployment value | Chỉ cho command không mang `recipients`: hết inspector Level 1.5 (D49), leg escrow kẹt/trả cọc hết lượt (D68), lệnh tiền remedy bị từ chối (D93). Không set thì các command này vào DLQ, không đoán địa chỉ |

**Địa chỉ người nhận ở đâu (sửa 26/11/2026):** mọi command khác mang `payload.recipients` bắt buộc (`notification-commands.yaml`), nên notification-service không giữ danh bạ Admin, Arbitrator, Software Buyer hay External Verifier. Service phát command giữ danh sách đó và đưa vào `recipients`: audit-service cho `audit_digest`/`audit_failure`/`milestone_anchor`, bank-service cho `security_lock_changed`/`verifier_key_anchor`/`reconciliation_mismatch`, contract-service cho mail Operator/Arbitrator của hợp đồng. Bản trước liệt kê `notification.softwareBuyerContacts`, `adminEmail`, `arbitratorEmail`, `externalVerifierContacts` ở đây, mâu thuẫn với contract nên đã bỏ. Notification-service chỉ kiểm `recipients[].role` có hợp với từng command không (mail integrity/security chỉ tới staff, §4 + #278), sai thì vào DLQ.

SMTP/SendGrid credential chỉ từ secret/env. MailHog dùng local development.

## 8. Security & Evidence Rules

- Không log OTP, full email body chứa OTP, access token hoặc attachment nhạy cảm.
- Snapshot/hash/OTS nhận từ owner service; notification không tự tính lại rồi tạo nguồn sự thật thứ hai.
- Evidence template immutable theo version; log giữ provider ID và sent time.
- Identity/recipient email do publisher xác định; notification validate format nhưng không được thay recipient theo input Admin tùy ý cho evidence mail.
- Verify failure fan-out không có gatekeeper đơn lẻ.

## 9. Known Limitations / Out of Scope

- ~~**Realtime notification channel:** in-app notification/WebSocket là enhancement; … Không có end-user API đọc log trong Phase 2 — Gateway đã bỏ route `/api/v1/notifications/**` (17/07/2026).~~ **Thay bằng §11 (04/12/2026, D147):** Phase 2 có thông báo trong app, API đọc/đánh dấu đã đọc, preferences email và WebSocket đẩy xuống. Deadline vẫn không phụ thuộc thời điểm đọc.
- Realtime chỉ 1 instance (broker trong bộ nhớ, giống conversation-service); scale ngang cần broker chung — ngoài Phase 2.
- Provider accepted không chứng minh người nhận đã đọc; email anchor chứng minh bản đã rời platform và có timestamp độc lập.
- Bounce/complaint reconciliation nâng cao ngoài golden flow; providerMessageId giữ đường mở rộng.
- Event payload mang email tạo PII trong broker; chấp nhận có chủ đích cho scope, hạn chế bằng private network, access control và retention broker.

## 10. Status — Notification-service Design

**Chốt:** event-driven cho notification nghiệp vụ/evidence; internal sync API chỉ cho OTP. Recipient email đi trong payload, không Feign ngược. Dedup theo event + recipient + notification type. Retry 3 lần + DLQ; OTP không gửi muộn sau khi caller đã nhận failure. `contract.delivered` bị loại bỏ.

**Cập nhật 19/07/2026 (quality sync 23/07/2026):** `contract_cancelled_requested` → `contract_terminated_requested` (template theo `terminationType`/`finalBreachingRole`, không theo initiatedBy); thêm 3 command mới: `breach_notice_requested`, `remedy_finalized_requested`, `milestone_funding_status_requested`. Quality resolution qua `remedy_finalized_requested` mang `qualityDisposition` cùng final attribution và không suy blame từ requester. Dedup key `(event_id, recipient_email, notification_type)` sẵn có cover được — mỗi statusType/terminationType map 1 notificationType riêng, cùng quy tắc đã chốt cho `milestone_status`.

**Cập nhật 17/07/2026:** thêm command `notification.contract_activation_failed_requested` (khoá cọc fail sau `SIGNED` — milestone-escrow §3.1); làm rõ 2 template dễ sót của `milestone_status` (`LEVEL2_OPTOUT_REQUESTED` có deadline, `BUYER_RECEIVE_REMINDER`); §3.3 chốt attachment `.ots` + snapshot render trong body, không PDF Phase 2; migration thêm DEFAULT sentinel + backfill `legacy:{user_id}` trước khi tạo unique index mới; xác nhận không có end-user API (Gateway bỏ route).

**Cập nhật 06/10/2026 (supersede phần “không PDF Phase 2” ở dòng trên):** final contract PDF nay là scope chính thức nhưng được render async ngoài transaction ký. Notification chỉ gửi sau `contract.document_generated`/document READY qua `notification.contract_document_ready_requested`, đính PDF và cả hai hash; dedup theo document + recipient + type.

## 11. Thông báo trong app + realtime (mới 04/12/2026, D147)

Lý do: trước 04/12 FE đã gọi `listMyNotifications` theo `supplementary-services-api.yaml` (thêm 30/11) nhưng design §9 vẫn ghi "không có end-user API" và gateway không route, nên chuông trả 404. Soát UX luồng ký (04/12) cho thấy bên kia không có cách nào biết "đối tác đã ký, đang chờ bạn" ngoài mở mail. D147 đưa thông báo trong app và đẩy realtime vào Phase 2.

### 11.1 Nguồn và người nhận

- **Nguồn duy nhất là các command `notification.*_requested` của §2.1.** Notification-service không tự nghe domain event để sinh thông báo; publisher vẫn quyết ai nhận (§1, §8). Không có command nào mới chỉ để phục vụ chuông: mỗi command vừa gửi mail vừa (nếu thuộc allow list §11.2) ghi thông báo trong app.
- Mỗi `payload.recipients[i]` có `userId` khác null → **1 dòng thông báo trong app** cho user đó. `userId` null (distribution list, liên hệ ngoài sàn) → chỉ email. Publisher nào muốn user thấy trên chuông phải điền `userId`; contract-service đã luôn điền (`OutboxContractEventPublisher.recipient`).
- Dòng trong app được ghi **lúc consume command**, cùng transaction với `NotificationLog` `PENDING`, **không phụ thuộc** email gửi thành công hay không, và không phụ thuộc preferences email (§11.4).
- Dedup: unique `(event_id, recipient_user_id, notification_type)`; replay command không tạo dòng thứ hai, không đẩy realtime lần hai.

### 11.2 Allow list: loại nào lên chuông

`type` trong API = `notificationType` của mail (§4, `notification-command-kinds.ts`), FE render câu chữ từ `type` + `contractId`/`milestoneId`; **không lưu, không trả body mail**.

| Lên chuông | `notificationType` |
|---|---|
| Hợp đồng | `CONTRACT_OFFER_RECEIVED`, `CONTRACT_TERMS_REVISED`, `CONTRACT_SIGNATURE_RECORDED`, `CONTRACT_ANCHOR` (đủ 2 chữ ký), `CONTRACT_ACTIVATED`, `CONTRACT_ACTIVATION_FAILED`, `ACTIVATION_CANCEL_REQUESTED`, `CONTRACT_FINAL_PDF`, `OFFER_WITHDRAWN`, `MUTUAL_TERMINATION_PROPOSED`, `MUTUAL_REPLACEMENT_PROPOSED`, `CONTRACT_MUTUAL_TERMINATION`, `CONTRACT_TERMINATED_FOR_BREACH`, `CONTRACT_MUTUAL_REPLACEMENT`, `CONTRACT_TERMINATED_FOR_FORCE_MAJEURE`, `CONTRACT_TERMINATED_FOR_ACTIVATION_FAILURE` (3 loại sau: D167), `CONTRACT_COMPLETED` |
| Giao hàng | `MILESTONE_FUNDING_REMINDER`, `MILESTONE_FUNDING_FAILED`, `MILESTONE_FUNDING_CURE_DEADLINE`, `MILESTONE_WEIGHED`, `MILESTONE_BUYER_RECEIVE_REMINDER`, `MILESTONE_CONFIRMED`, `MILESTONE_ANCHOR`, `MILESTONE_LEVEL2_OPTOUT_REQUESTED`, `MILESTONE_PROVISIONAL_LEVEL2` |
| Tranh chấp | `MILESTONE_FLAGGED`, `MILESTONE_FORCE_MAJEURE`, `BREACH_NOTICE`, `REMEDY_FINALIZED`, `MILESTONE_PENALTY`, `LEVEL1_5_INSPECTOR_ASSIGNED`, `LEVEL1_5_INSPECTOR_CANCELLED` |
| Tài khoản / lô / danh mục | `USER_KYC_RESULT`, `PLOT_EVIDENCE_REQUESTED`, `CATEGORY_APPROVED`, `CATEGORY_REJECTED`, `LISTING_MODERATION` (D161), các loại tổ chức/lời mời của D132 khi implement |

**Không** lên chuông (chỉ email): mọi `*_OTP`, `VERIFY_EMAIL_OTP`, khôi phục tài khoản, `USER_LOCK_CHANGED`, staff/licence (D141), cảnh báo vận hành (`AUDIT_*`, `RECONCILIATION_MISMATCH`, `SECURITY_LOCK_CHANGED`, `VERIFIER_KEY_ANCHOR`, `ESCROW_LEG_*`, `ESCROW_REMEDY_*`, `LEVEL1_5_WAITING_*`/`LEVEL1_5_STILL_WAITING`/`LEVEL1_5_ASSIGNED_AFTER_WAIT`), mail gửi tổ chức Level 2 ngoài sàn (`LEVEL2_COMMISSION_*`). Command mới sau này phải ghi rõ ở §4 có lên chuông hay không.

### 11.3 Dữ liệu

Bảng `in_app_notification`:

| Cột | Ghi chú |
|---|---|
| `notification_id` UUID PK | trả ra API |
| `recipient_user_id` VARCHAR(255) | từ `recipients[i].userId` |
| `notification_type` VARCHAR | theo §11.2 |
| `event_id` VARCHAR | command eventId, phục vụ dedup |
| `contract_id`, `milestone_id` UUID nullable | lấy từ payload nếu có |
| `created_at` TIMESTAMP | `occurredAt` của command |
| `read_at` TIMESTAMP nullable | |

Index `(recipient_user_id, created_at DESC)` và `(recipient_user_id) WHERE read_at IS NULL` cho `unreadCount`. Phase 2 không có job xoá.

Bảng `notification_preference`: `user_id` PK, `email_contract`, `email_delivery`, `email_dispute`, `email_money` (BOOLEAN, mặc định `true`), `updated_at`. Chưa có dòng = mọi nhóm bật.

### 11.4 API (owner notification-service, qua gateway)

- `GET /api/v1/notifications/mine` (`listMyNotifications`): của caller (`X-User-Id`), mới nhất trước, lọc `unread`, phân trang, kèm `unreadCount`.
- `POST /api/v1/notifications/mine/read` (`markMyNotificationsRead`): danh sách id hoặc bỏ trống = tất cả; id của người khác bỏ qua im lặng. Sau khi đánh dấu, đẩy `unreadCount` mới qua socket (§11.5) để tab khác cập nhật.
- `GET`/`PUT /api/v1/notifications/preferences`: chỉ **email**, 4 nhóm. Không tắt được thông báo trong app. Luôn gửi mail bất kể preferences: mọi OTP; mail pháp lý/bằng chứng (`CONTRACT_ANCHOR`, `CONTRACT_FINAL_PDF`, `MILESTONE_ANCHOR`, `CONTRACT_MUTUAL_TERMINATION`, `CONTRACT_TERMINATED_FOR_BREACH`, `CONTRACT_MUTUAL_REPLACEMENT`, `CONTRACT_TERMINATED_FOR_FORCE_MAJEURE`, `CONTRACT_TERMINATED_FOR_ACTIVATION_FAILURE`, `OFFER_WITHDRAWN`, `BREACH_NOTICE`, `REMEDY_FINALIZED`); và mọi mail có deadline (`MUTUAL_TERMINATION_PROPOSED`, `MUTUAL_REPLACEMENT_PROPOSED`, `MILESTONE_FUNDING_CURE_DEADLINE`, `MILESTONE_LEVEL2_OPTOUT_REQUESTED`, `MILESTONE_BUYER_RECEIVE_REMINDER`, `CONTRACT_ACTIVATION_FAILED`, `ACTIVATION_CANCEL_REQUESTED`) vì email là kênh authoritative. Còn lại map nhóm: `CONTRACT_*`/`OFFER_*` → contract; `MILESTONE_WEIGHED`/`CONFIRMED`/`FUNDING_REMINDER` → delivery; `MILESTONE_FLAGGED`/`FORCE_MAJEURE`/`PENALTY`/`LEVEL1_5_*` → dispute; `MILESTONE_FUNDING_FAILED`/`PROVISIONAL_LEVEL2` → money. Bỏ mail vì preferences ghi `NotificationLog` trạng thái `SKIPPED_BY_PREFERENCE` (không phải `FAILED`).

### 11.5 Realtime: `GET /ws/v1/notifications` (`subscribeNotificationPushes`)

- WebSocket **chỉ đẩy xuống**, cùng kiểu `/ws/v1/conversations` (conversation design): gateway kiểm vé dùng 1 lần lúc bắt tay (`POST /api/v1/ws-tickets` rồi `?ticket=`, api-gateway design §2.1, D160 — sửa 22/12/2026, thay "JWT lúc bắt tay" vì browser không gắn được header), gateway chuyển `X-User-*` như HTTP; client không gửi gì lên.
- Sau khi transaction ghi dòng trong app commit, đẩy tới **mọi socket đang mở của `recipient_user_id`**: `{kind: "NOTIFICATION", notificationId, type, contractId, milestoneId, createdAt, unreadCount}`. Sau `markMyNotificationsRead`: `{kind: "UNREAD_COUNT", unreadCount}`.
- Không đảm bảo giao: mất kết nối hay không có socket thì thôi; client mở lại socket thì gọi `listMyNotifications` để đồng bộ. Không queue, không replay.
- Broker trong bộ nhớ, 1 instance (§9).

### 11.6 Việc theo owner

- notification-service (#897): §11.1–§11.5, template mail cho 3 command mới ở §4 (tiếng Việt, D146).
- contract-service: phát 3 command mới ở §4 (`contract_offer_received_requested` khi tạo offer và khi PATCH terms; `contract_signature_recorded_requested` khi verify ghi chữ ký thứ nhất; `contract_activated_requested` cùng chỗ phát `contract.activated`), khai báo queue trước trong `ConsumerQueuesDeclaredAhead` (outbox publish `mandatory=true`).
- api-gateway (#906): route `/api/v1/notifications/**` (authenticated) + `/ws/v1/notifications` (upgrade, như conversations).
- FE: map `type` §11.2 → câu chữ (thay bộ type trong mock), mở socket sau đăng nhập, cập nhật chuông khi có push.

---

*Design bổ sung: 16/07/2026 · Sync role SRS v1.6: 12/10/2026 ·  Rà soát cross-service + sửa: 17/07/2026 · Cập nhật 19/07/2026 (đợt 6 — terminated/breach/remedy/funding commands) · Chưa code · Sẵn sàng đồng bộ vào SDS/Architecture ở lần regenerate kế tiếp.*
