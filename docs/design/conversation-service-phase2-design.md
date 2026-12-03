---
name: conversation-service-phase2-design
description: "conversation-service — chat buyer–seller theo RFQ và theo hợp đồng; tin lưu như bằng chứng; REST gửi, websocket đẩy."
status: DESIGNED — chưa code.
metadata:
  type: design
  phase: 2
  owner: Hưng
  decisions: "D131 (01/12/2026), D130, D132"
  related: "rfq-service-phase2-design.md; data-governance-phase2-design.md §5.4, §8; hash-chain-phase2-design.md; api-gateway-phase2-design.md §3"
---

## 1. Bối cảnh & Scope

Chỗ buyer và seller nói chuyện về **một nhu cầu mua** (trước offer) và về **một hợp đồng** (khi đã có offer, đang giao). Không phải chat tự do giữa hai tổ chức bất kỳ.

**Chat không ràng buộc.** Khung chat luôn ghi "Chỉ điều khoản trong hợp đồng có hiệu lực". Đổi giá/lượng/lịch phải qua luồng sửa điều khoản hoặc điều chỉnh giá hiện có; kết quả quay lại chat thành tin hệ thống. Khi tranh chấp, chat là bằng chứng tham khảo cho ARBITRATOR, không phải điều khoản.

Trao đổi số điện thoại qua chat: chấp nhận rủi ro, Điều khoản sử dụng cấm giao dịch ngoài sàn (`terms-of-use.md` khoản 4.5). Không lọc nội dung ở v1.

## 2. Domain Model

### 2.1 `Conversation`

| Field | Ghi chú |
|---|---|
| `conversationId` | UUID |
| `buyerOrganizationId`, `sellerOrganizationId` | Hai tổ chức (D132). Mọi thành viên của hai tổ chức xem được |
| `rfqId` | nullable — cuộc theo RFQ |
| `contractIds` | 0..n hợp đồng gắn vào cuộc |
| `origin` | `RFQ \| DIRECT_OFFER` |
| `sellerVisible` | boolean — §2.2 |
| `status` | `OPEN \| READ_ONLY` |

**Một cặp buyer–seller trong một bối cảnh = đúng một cuộc trao đổi:**

- Theo RFQ: UNIQUE `(rfqId, sellerOrganizationId)`. Buyer bấm "Nhắn người bán" từ kết quả RFQ hoặc hệ thống giới thiệu tự động đều dùng chung cuộc này. Hợp đồng sinh ra từ cuộc đó gắn vào cuộc đó (một cuộc có thể nhiều hợp đồng).
- Offer gửi thẳng từ chợ (không qua RFQ): mở cuộc `DIRECT_OFFER` lúc nhận `contract.created` không có `conversationId`, gắn đúng hợp đồng đó.
- `READ_ONLY` khi mọi hợp đồng gắn vào cuộc đã ở trạng thái cuối (`SETTLED`, `WITHDRAWN`, `TERMINATED`, `SUPERSEDED`, `ACTIVATION_FAILED`) **và** (cuộc không theo RFQ hoặc RFQ đã `CLOSED`). Cuộc theo RFQ còn `OPEN` vẫn chat được.

### 2.2 Tin giới thiệu chỉ buyer thấy

Cuộc mở bằng `rfq.listing_introduced` có `sellerVisible = false`: chỉ tổ chức buyer thấy tin giới thiệu. Buyer gửi tin đầu tiên → `sellerVisible = true`, seller thấy cuộc trao đổi kèm tóm tắt RFQ phiên bản mới nhất. RFQ của buyer không lộ cho seller nào buyer chưa chọn (D130). Cuộc buyer tự mở thì `sellerVisible = true` ngay.

### 2.3 `Message`

| Field | Ghi chú |
|---|---|
| `messageId` | UUID, thứ tự theo `sequence` tăng dần trong cuộc |
| `type` | `TEXT \| LISTING_CARD \| AUTO_INTRODUCTION \| SYSTEM` |
| `senderUserId`, `senderOrganizationId` | null với `SYSTEM`/`AUTO_INTRODUCTION` |
| `text` | ≤ 4000 ký tự (`TEXT`) |
| `listingId` | `LISTING_CARD`, `AUTO_INTRODUCTION` |
| `systemEvent` | `SYSTEM`: `RFQ_UPDATED`, `OFFER_SENT`, `CONTRACT_SIGNED`, `CONTRACT_ACTIVATED`, `OFFER_WITHDRAWN`, `CONTRACT_TERMINATED`, `CONTRACT_SETTLED`, `TERMS_CHANGED` |
| `contractId`, `rfqVersion` | tham chiếu khi có |
| `contentHash` | SHA-256 nội dung chuẩn hoá |
| `createdAt` | |

- Thẻ listing chỉ seller đính listing của chính tổ chức mình. Buyer bấm "Gửi offer" trên thẻ → FE mở form `createContract` điền sẵn listing, kèm `rfqId` + `conversationId`.
- v1 không gửi file.

### 2.4 Lưu như bằng chứng (D131)

- **Không sửa, không xoá** tin (kể cả người gửi). Bảng insert-only.
- Mỗi tin có `contentHash`; mỗi cuộc giữ hash nối chuỗi (`prevHash`) để phát hiện chèn/xoá. Định kỳ neo hash đầu chuỗi sang audit-service như các bằng chứng khác (hash-chain design).
- OPERATOR/ARBITRATOR **chỉ đọc khi có dispute** (milestone `CONTESTED`/breach case mở trên hợp đồng gắn cuộc), phải nêu lý do; mỗi lần đọc ghi read-audit (data-governance §8). Không có quyền đọc chat thường ngày.
- **Kiểm dispute (03/12/2026, #868):** ngay trước mỗi lần đọc, conversation-service gọi `GET /internal/v1/contracts/{contractId}/dispute-status` (contract-service, `getContractDisputeStatus`) cho từng hợp đồng gắn cuộc; `open = true` ở ít nhất một hợp đồng mới cho đọc. Không trả lời được → từ chối (fail-closed). Hỏi đồng bộ lúc đọc thay vì giữ bản sao trạng thái từ event, nên dispute vừa đóng là chặn đọc ngay.
- Nhân viên tìm `conversationId` qua `GET /api/v1/admin/conversations?contractId=` (`listConversationsForStaff`): chỉ trả metadata, không có nội dung tin, nên không cần dispute và không ghi read-audit. Cần vì cuộc của hợp đồng `DIRECT_OFFER` tạo bất đồng bộ, `ContractResponse.conversationId` có thể null.
- Thời hạn lưu theo nhóm bằng chứng hợp đồng trong data-governance retention matrix.

## 3. Gửi và nhận tin

- **Gửi luôn qua REST** `POST /api/v1/conversations/{id}/messages` với `Idempotency-Key`: kiểm quyền, chống trùng, ghi tin, ghi outbox trong một chỗ.
- **Websocket chỉ đẩy xuống**: `GET /ws/v1/conversations` (upgrade). Xác thực JWT lúc bắt tay qua gateway; server đẩy `{conversationId, messageId, sequence}` cho thành viên hai tổ chức đang kết nối. Không nhận lệnh gửi tin qua websocket.
- Mất kết nối → FE gọi `GET …/messages?afterSequence=` lấy bù. REST + DB là nguồn sự thật.
- 1 instance: broker trong bộ nhớ là đủ; nhiều instance sau này cần broker chung (RabbitMQ) — Known Limitation.
- Đếm tin chưa đọc theo người: `conversation_read_marker (conversationId, userId, lastReadSequence)`.
- Email "có tin mới": chưa làm v1.

## 4. Quyền

| Hành động | Ai |
|---|---|
| Đọc cuộc, đọc tin | Mọi thành viên của tổ chức buyer hoặc seller của cuộc (seller chỉ khi `sellerVisible`) |
| Mở cuộc từ RFQ | Thành viên có quyền giao dịch của tổ chức buyer sở hữu RFQ |
| Gửi `TEXT` | Thành viên có quyền giao dịch của một trong hai tổ chức; cuộc `OPEN` |
| Gửi `LISTING_CARD` | Thành viên có quyền giao dịch của tổ chức seller, listing của tổ chức đó |
| Đọc khi dispute | OPERATOR, ARBITRATOR — §2.4 |

Quyền kiểm ở server mỗi request (thành viên bị gỡ mất quyền ngay — D132), conversation-service hỏi user-service `getOrganizationMembershipInternal` (cache ngắn).

## 5. Events

| Event | Hướng | Xử lý |
|---|---|---|
| `rfq.listing_introduced` | rfq → conversation | Tạo/dùng lại cuộc, chèn `AUTO_INTRODUCTION` |
| `contract.created` (+`rfqId`, `conversationId`, tổ chức hai bên) | contract → conversation | Gắn hợp đồng vào cuộc hoặc mở `DIRECT_OFFER`; tin `OFFER_SENT` |
| `contract.signed`, `contract.activated`, `contract.withdrawn`, `contract.terminated`, `contract.settled`, `contract.activation_failed` | contract → conversation | Tin hệ thống tương ứng; tính lại `READ_ONLY` |

Dedup theo `eventId`; DLX riêng `agricontract.conversation.dlx` + `.dlq` + `DlqMonitor`.

## 6. Database (gợi ý)

`conversation` (UNIQUE `(rfq_id, seller_organization_id)` khi `rfq_id` not null), `conversation_contract`, `message` (insert-only, `sequence`, `content_hash`, `prev_hash`), `conversation_read_marker`, `staff_read_audit`, `processed_event`, `event_outbox`.

## 7. Known Limitations

- Không lọc thông tin liên lạc, không gửi file, không email báo tin mới.
- Websocket broker in-memory, chỉ 1 instance.
- Chat không có giá trị ràng buộc; nội dung chỉ dùng tham khảo khi tranh chấp.

## 8. Status

DESIGNED 02/12/2026 (D131). Code: Hưng.
