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
| `kind` | `RFQ \| CONTRACT` (D151, 09/12/2026) |
| `rfqId` | cuộc `RFQ`: RFQ của cuộc. Cuộc `CONTRACT`: RFQ hợp đồng sinh ra (nếu có), chỉ để tham chiếu |
| `contractId` | cuộc `CONTRACT`: đúng 1 hợp đồng; cuộc `RFQ`: null |
| `sellerVisible` | boolean — §2.2 |
| `status` | `OPEN \| READ_ONLY` |

**Hai loại cuộc, tách hẳn (D151, 09/12/2026):**

- **Cuộc `RFQ`** — chat trước offer: UNIQUE `(rfqId, sellerOrganizationId)`. Buyer bấm "Nhắn người bán" từ kết quả RFQ hoặc hệ thống giới thiệu tự động đều dùng chung cuộc này. `READ_ONLY` ngay khi RFQ `CLOSED` (buyer đóng hoặc hết hạn); buyer vẫn gửi offer từ kết quả cũ, offer mở cuộc hợp đồng.
- **Cuộc `CONTRACT`** — **mỗi hợp đồng đúng 1 cuộc**, mở lúc nhận `contract.created` (kể cả hợp đồng gửi từ cuộc RFQ, kể cả offer thẳng từ chợ). Không nối, không chép tin của cuộc RFQ sang: 1 cuộc RFQ có thể ra nhiều hợp đồng (rút offer gửi lại, offer hết hạn D139, thay hợp đồng D128). `READ_ONLY` khi hợp đồng ở trạng thái cuối (`SETTLED`, `WITHDRAWN`, `TERMINATED`, `SUPERSEDED`, `ACTIVATION_FAILED`).
- Lý do tách (Cường): chat trước khi ký không có giá trị pháp lý; ARBITRATOR chỉ cần, và chỉ được, đọc đúng cuộc của hợp đồng tranh chấp; cuộc đóng theo hợp đồng nên không làm phiền nhau sau khi xong.

### 2.2 Tin giới thiệu chỉ buyer thấy

Chỉ áp cho cuộc `RFQ`. Cuộc mở bằng `rfq.listing_introduced` có `sellerVisible = false`: chỉ tổ chức buyer thấy tin giới thiệu. Buyer gửi tin đầu tiên → `sellerVisible = true`, seller thấy cuộc trao đổi kèm tóm tắt RFQ phiên bản mới nhất. RFQ của buyer không lộ cho seller nào buyer chưa chọn (D130). Cuộc buyer tự mở và mọi cuộc `CONTRACT` thì `sellerVisible = true` ngay.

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
- Mỗi tin có `contentHash`; mỗi cuộc giữ hash nối chuỗi (`prevHash`) để phát hiện chèn/xoá.
- **Neo mỗi giờ (D151):** job `@Scheduled` mỗi giờ, với mỗi cuộc `CONTRACT` có tin mới kể từ lần neo trước, ghi `conversation.chain_head_recorded {conversationId, contractId, lastSequence, headHash, recordedAt}` vào outbox; audit-service ghi `CONVERSATION_CHAIN_HEAD` (hash-chain §2.4), rồi chain tự neo OpenTimestamps. Người có quyền DB viết lại cả chuỗi sẽ lệch hash đã neo. Cuộc `RFQ` không neo: không gắn hợp đồng, không bao giờ vào tranh chấp.
- OPERATOR/ARBITRATOR **chỉ đọc cuộc `CONTRACT` khi hợp đồng của nó có dispute** (milestone `CONTESTED`/breach case mở); cuộc `RFQ` nhân viên không bao giờ đọc (409), phải nêu lý do; mỗi lần đọc ghi read-audit (data-governance §8). Không có quyền đọc chat thường ngày.
- **Kiểm dispute (03/12/2026, #868):** ngay trước mỗi lần đọc, conversation-service gọi `GET /internal/v1/contracts/{contractId}/dispute-status` (contract-service, `getContractDisputeStatus`) cho hợp đồng của cuộc; `open = true` mới cho đọc. Không trả lời được → từ chối (fail-closed). Hỏi đồng bộ lúc đọc thay vì giữ bản sao trạng thái từ event, nên dispute vừa đóng là chặn đọc ngay.
- Nhân viên tìm `conversationId` qua `GET /api/v1/admin/conversations?contractId=` (`listConversationsForStaff`): chỉ trả metadata, không có nội dung tin, nên không cần dispute và không ghi read-audit. Cần vì cuộc `CONTRACT` tạo bất đồng bộ từ `contract.created`, contract-service không biết `conversationId` của nó. Thành viên tìm cuộc của hợp đồng bằng `listMyConversations?contractId=`.
- Thời hạn lưu theo nhóm bằng chứng hợp đồng trong data-governance retention matrix.

## 3. Gửi và nhận tin

- **Gửi luôn qua REST** `POST /api/v1/conversations/{id}/messages` với `Idempotency-Key`: kiểm quyền, chống trùng, ghi tin, ghi outbox trong một chỗ.
- **Websocket chỉ đẩy xuống**: `GET /ws/v1/conversations` (upgrade). Xác thực bằng vé dùng 1 lần lúc bắt tay qua gateway (`POST /api/v1/ws-tickets` rồi `?ticket=`, api-gateway design §2.1, D160 — sửa 22/12/2026); server đẩy `{conversationId, messageId, sequence}` cho thành viên hai tổ chức đang kết nối. Không nhận lệnh gửi tin qua websocket.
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

**Chủ RFQ / listing (D150, 09/12/2026):** hỏi đồng bộ lúc cần, không học từ event — `getRfqSummaryInternal` (rfq-service, có `buyerOrganizationId`) cho "Mở cuộc từ RFQ"; `getListingOwnerInternal` (product-service) cho "Mở cuộc từ RFQ" và "Gửi `LISTING_CARD`". Trước đây chỉ biết qua event nên listing chưa từng có event bị 503. Không trả lời được → 503 (fail-closed).

## 5. Events

| Event | Hướng | Xử lý |
|---|---|---|
| `rfq.listing_introduced` | rfq → conversation | Tạo/dùng lại cuộc `RFQ`, chèn `AUTO_INTRODUCTION` |
| `rfq.updated` / `rfq.closed` | rfq → conversation | Tin `RFQ_UPDATED` vào các cuộc `RFQ` của RFQ / chuyển chúng sang `READ_ONLY` (không có tin) |
| `contract.created` (+`rfqId`, tổ chức hai bên) | contract → conversation | Mở cuộc `CONTRACT` mới cho hợp đồng; tin `OFFER_SENT` |
| `contract.terms_revised` | contract → conversation | Tin `TERMS_CHANGED` |
| `contract.signed`, `contract.activated`, `contract.withdrawn`, `contract.terminated`, `contract.settled`, `contract.activation_failed` | contract → conversation | Tin hệ thống tương ứng trong cuộc `CONTRACT` (`activation_failed` → `CONTRACT_TERMINATED`: contract-service chỉ publish event này khi kích hoạt thất bại); trạng thái cuối → `READ_ONLY` |
| `conversation.chain_head_recorded` | conversation → audit | §2.4, mỗi giờ |

Dedup theo `eventId`; DLX riêng `agricontract.conversation.dlx` + `.dlq` + `DlqMonitor`. Exchange: rfq-service publish lên `agricontract.rfq`; conversation-service publish lên `agricontract.conversation` (quy ước `agricontract.<domain>`).

## 6. Database (gợi ý)

`conversation` (`kind`; UNIQUE `(rfq_id, seller_organization_id)` cho cuộc `RFQ`; UNIQUE `contract_id` cho cuộc `CONTRACT`), `message` (insert-only, `sequence`, `content_hash`, `prev_hash`), `conversation_read_marker`, `staff_read_audit`, `processed_event`, `event_outbox`.

## 7. Known Limitations

- Không lọc thông tin liên lạc, không gửi file, không email báo tin mới.
- Websocket broker in-memory, chỉ 1 instance.
- Thành viên bị gỡ vẫn nhận push (chỉ `{conversationId, messageId, sequence}`) trên socket đang mở tới khi kết nối lại; mọi lần đọc nội dung qua REST đều kiểm lại thành viên.
- Neo mỗi giờ (§2.4): tin gửi sau lần neo gần nhất bị viết lại trước lần neo kế thì không phát hiện được (hở tối đa 1 giờ).
- Chat không có giá trị ràng buộc; nội dung chỉ dùng tham khảo khi tranh chấp.

## 8. Status

DESIGNED 02/12/2026 (D131). Sửa 09/12/2026: tách cuộc `RFQ` / `CONTRACT` + neo mỗi giờ (D151), tra chủ RFQ/listing đồng bộ (D150). Code: Hưng (#840).
