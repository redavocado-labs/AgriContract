---
name: rfq-service-phase2-design
description: "rfq-service — yêu cầu mua (RFQ) của buyer, chấm điểm listing phù hợp, giới thiệu tự động có consent. Không tạo offer, không giữ hàng."
status: DESIGNED — chưa code.
metadata:
  type: design
  phase: 2
  owner: Long
  stack: "Java 17 / Spring Boot 3 (cùng khuôn user/product-service)"
  decisions: "D130 (01/12/2026), D131, D132, D136"
  related: "conversation-service-phase2-design.md; product-phase2-design.md §8d; user-service-phase2-design.md §10–§12; milestone-escrow-phase2-design.md (createContract)"
---

## 1. Bối cảnh & Scope

Buyer đăng nhu cầu mua (RFQ). rfq-service tìm listing phù hợp, chấm điểm, hiện cho buyer và — nếu cả hai bên đã bật consent — tự gửi tin giới thiệu vào hộp trao đổi của buyer.

**rfq-service KHÔNG tạo offer và KHÔNG giữ hàng** (D130). Offer chỉ sinh khi buyer tự chọn listing và bấm gửi qua `createContract` hiện có; lúc đó contract-service mới gọi product-service giữ hàng. Lý do: nếu tự gửi offer cho 3 seller cùng lúc, nhu cầu 10 tấn sẽ giữ 30 tấn tồn của thị trường.

Ngoài scope: chia đơn tự động, đấu giá, RFQ công khai cho seller duyệt (seller không có màn danh sách RFQ), mặt hàng khác cà phê.

## 2. Domain Model — `Rfq`

| Field | Loại | Ghi chú |
|---|---|---|
| `rfqId` | UUID | |
| `buyerOrganizationId` | UUID | Tổ chức mua (D132: bên giao dịch là tổ chức). Mọi thành viên của tổ chức xem được RFQ |
| `createdByUserId` | UUID | Thành viên có quyền giao dịch đã tạo |
| `coffeeType` | `ARABICA \| ROBUSTA` | Không sửa được sau khi tạo (đổi loại = RFQ mới) |
| `maxMoisturePercent`, `maxForeignMatterPercent`, `maxBlackBrokenBeansPercent` | DECIMAL(5,2) | Mức tối đa buyer chấp nhận, cùng 3 chỉ số `CoffeeQualitySpec` của listing |
| `quantityKg` | DECIMAL | Lượng cần, kg |
| `priceCeiling` | money string VND/kg | Giá trần mong muốn (chấm điểm, không loại) |
| `sourceProvinceCodes` | list mã tỉnh, có thể rỗng | Tỉnh nguồn hàng mong muốn; rỗng = không quan tâm |
| `needByDate` | DATE | Cần hàng trước ngày |
| `requireEudrPass` | boolean, mặc định `false` | Bật thì listing chưa đạt EUDR bị loại |
| `note` | TEXT nullable | Mô tả thêm, không dùng để chấm điểm |
| `status` | `DRAFT \| OPEN \| CLOSED` | §2.1 |
| `closeReason` | `BUYER_CLOSED \| EXPIRED` nullable | |
| `version` | int ≥ 1 | Tăng mỗi lần sửa khi đang `OPEN` (§2.2) |
| `publishedAt`, `expiresAt`, `closedAt` | TIMESTAMP | `expiresAt` ≤ `publishedAt + 30 ngày` |
| `copiedFromRfqId` | UUID nullable | RFQ được tạo bằng "tạo mới từ RFQ cũ" |

Nơi giao hàng và điều khoản hợp đồng (đặt cọc, chia đợt) **không** nằm ở RFQ: buyer điền lúc tạo offer như luồng hiện có.

### 2.1 Vòng đời

```text
DRAFT ──publish──▶ OPEN ──buyer close──▶ CLOSED(BUYER_CLOSED)
                     └────hết hạn──────▶ CLOSED(EXPIRED)
```

- `DRAFT`: chưa match, chưa ai thấy ngoài tổ chức buyer. Xoá được (`DELETE /api/v1/rfqs/{rfqId}`, 03/12/2026, #868) vì chưa có match, consent hay cuộc trao đổi nào gắn vào; `OPEN`/`CLOSED` không xoá, chỉ đóng.
- `OPEN`: match chạy (§3); giới thiệu tự động chạy nếu có consent.
- `CLOSED`: dừng match và dừng giới thiệu mới. Cuộc trao đổi theo RFQ chuyển **chỉ đọc** (D151, 09/12/2026); buyer **vẫn gửi offer** từ kết quả cũ, offer mở cuộc chat riêng của hợp đồng (conversation §2.1).
- Không tự đóng khi đã gửi offer đủ lượng: offer chưa chắc được ký. RFQ hiển thị `offeredQuantityKg` (tổng lượng các offer gắn RFQ đang `OFFERED/NEGOTIATING`) và `signedQuantityKg` (đã `SIGNED/ACTIVE/SETTLED`) để buyer tự quyết.
- Không mở lại `CLOSED`; chỉ "tạo RFQ mới từ RFQ cũ" (chép nội dung, consent và kết quả match không chép).
- Hạn: tối đa 30 ngày, mặc định 14 ngày. Gia hạn được nhưng tổng thời gian mở ≤ 30 ngày tính từ `publishedAt`. Job đóng RFQ quá hạn.
- Tối đa **20 RFQ `OPEN` mỗi tổ chức buyer** (chống spam match) → 409 `RFQ_OPEN_LIMIT`.

### 2.2 Sửa RFQ đang mở

- Sửa được mọi trường trừ `coffeeType`. Mỗi lần sửa tạo phiên bản mới (`rfq_version` lưu nguyên nội dung từng phiên bản) và chạy match lại.
- **Không** bắt buyer bật lại consent nhận giới thiệu: chính buyer sửa điều kiện. Bằng chứng giữ qua phiên bản: tin giới thiệu và bản ghi consent đều mang `rfqVersion`.
- Seller đã được giới thiệu ở phiên bản trước **không** được giới thiệu lại (mỗi seller tối đa 1 lần / RFQ). Seller trước trượt nay đạt thì được giới thiệu. Tin giới thiệu cũ không thu hồi.
- Seller đang trao đổi thấy tóm tắt RFQ theo phiên bản mới nhất kèm "Buyer đã sửa yêu cầu lúc …" (conversation-service đọc qua `getRfqSummaryInternal`).
- Giảm `quantityKg` xuống dưới `offeredQuantityKg`: cho, chỉ cảnh báo; không rút offer nào.

## 3. Matching

Chạy phía server khi RFQ `publish`, khi RFQ được sửa, và khi nhận `listing.changed` (listing mới, sửa, mở lại) cho mọi RFQ `OPEN` cùng `coffeeType`.

### 3.1 Điều kiện bắt buộc (loại)

product-service lọc trong `POST /internal/v1/listings/match-candidates` (product design §8d):

1. Đúng `coffeeType`.
2. Listing đang mở, còn hàng (`quantityAvailable > 0`; listing cũ `quantityAvailable = NULL` coi như hết).
3. `minOrderQuantity ≤ quantityKg` của RFQ (không thì buyer không tạo nổi offer hợp lệ).
4. Seller không bị khoá uy tín (rfq-service đọc `getPublicReputationSummaries`, khoá theo tổ chức — D132).
5. Nếu `requireEudrPass`: listing chỉ gồm lô `eudr_status = PASS` (product design §2.2.6).

Tổ chức mua không bao giờ trùng tổ chức bán (vai trò gắn tổ chức — D132), nên không cần điều kiện tự mua bán; contract-service vẫn chặn ở server.

### 3.2 Điểm phù hợp (tổng 100)

| Tiêu chí | Điểm tối đa | Công thức |
|---|---|---|
| Chất lượng | 40 (mỗi chỉ số 40/3) | Với mỗi chỉ số: giá trị listing `v`, mức buyer `L`. `v ≤ L` → đủ; ngược lại `over = (v − L) / L`, điểm = phần × max(0, 1 − over / 0.20). Listing chưa khai chất lượng (`legacyQualitySpecMissing`) → 0 cả mục |
| Giá | 30 | `askingUnitPrice ≤ priceCeiling` → 30; ngược lại `over = (p − C) / C`, điểm = 30 × max(0, 1 − over / 0.10) |
| Ngày có hàng | 15 | `estimatedAvailabilityDate ≤ needByDate` → 15; trễ `d` ngày → 15 × max(0, 1 − d / 14); không khai → 0 (không loại) |
| Tỉnh | 10 | `sourceProvinceCodes` rỗng hoặc giao với tỉnh các lô của listing → 10; ngược lại 0 |
| Lượng | 5 | 5 × min(1, `quantityAvailable` / `quantityKg`) — cố ý nhẹ để lô nhỏ vẫn được giới thiệu |

- Tính bằng số thập phân chính xác (không float); so ngưỡng trên **điểm chưa làm tròn**; hiển thị làm tròn 1 chữ số.
- Uy tín seller **không** vào điểm (seller mới không bị chìm), chỉ hiển thị cạnh kết quả.
- Ví dụ: không khai ngày có hàng, còn lại hoàn hảo → 85. Đắt hơn trần 5% → 85. Lô 2/10 tấn → 96. Một chỉ số vượt 10% → 93,3. Hai chỉ số vượt hẳn 20% → 73,3 (trượt).

### 3.3 Ngưỡng và kết quả

- **Ngưỡng 75** (D130, thay 80% của file quyết định ban đầu) cho cả màn kết quả lẫn giới thiệu tự động. Listing dưới 75 không hiện.
- Kết quả xếp điểm cao → thấp, mỗi dòng có bảng tiêu chí (điểm từng mục + vì sao) để buyer thấy cái gì khớp.
- Kết quả lưu ở `rfq_match` theo `(rfqId, rfqVersion, listingId)` với `listingVersionToken` lúc chấm; listing đổi thì chấm lại.

## 4. Giới thiệu tự động

Điều kiện, kiểm **ngay trước khi gửi** (kể cả tin đã xếp hàng):

1. RFQ `OPEN`.
2. Buyer có consent `RFQ_AUTO_INTRODUCTION` còn hiệu lực cho đúng RFQ này (sổ consent — user-service §12).
3. Seller có consent `LISTING_AUTO_INTRODUCTION` còn hiệu lực cho đúng listing này.
4. Điểm ≥ 75 trên phiên bản RFQ hiện tại.
5. Chưa từng giới thiệu tổ chức seller này cho RFQ này (`rfq_introduction` UNIQUE `(rfqId, sellerOrganizationId)`).

Đủ điều kiện → ghi `rfq_introduction` + outbox event `rfq.listing_introduced` trong cùng transaction. conversation-service tạo (hoặc dùng lại) cuộc trao đổi RFQ–seller và chèn tin nhãn "Giới thiệu tự động" **chỉ buyer thấy** cho tới khi buyer trả lời (conversation design §2.2). RFQ của buyer không lộ cho seller nào buyer chưa chọn.

Tắt consent hoặc RFQ đóng → dừng ngay; tin đã gửi giữ nguyên (bằng chứng).

## 5. Gắn offer với RFQ

- `createContract` nhận thêm `rfqId`, `conversationId` tuỳ chọn (golden-flow-api). contract-service chỉ lưu và phát lại trong `contract.created`; không gọi rfq-service lúc tạo.
- rfq-service consume `contract.created` (có `rfqId`), `contract.signed`, `contract.withdrawn`, `contract.terminated`, `contract.activation_failed` để cập nhật `offeredQuantityKg`/`signedQuantityKg`. Dedup theo `eventId` (`processed_event`).
- Buyer gửi offer cho nhiều seller trong cùng RFQ được phép; tổng vượt `quantityKg` chỉ cảnh báo trên màn xác nhận. Mỗi offer giữ hàng riêng trên listing của seller đó.

## 6. API & Events

API (supplementary-services-api.yaml, `x-owner: rfq-service`):

| Operation | Ghi chú |
|---|---|
| `createRfq`, `updateRfq`, `publishRfq`, `closeRfq`, `copyRfq` | BUYER, quyền giao dịch của tổ chức; mọi write có `Idempotency-Key` |
| `listMyRfqs`, `getRfq` | Mọi thành viên tổ chức buyer |
| `listRfqMatches` | Kết quả ≥ 75, xếp điểm, kèm bảng tiêu chí |
| `getRfqSummaryInternal` | service-to-service cho conversation-service |

Bật/tắt nhận giới thiệu đi qua sổ consent của user-service (`RFQ_AUTO_INTRODUCTION`, scope RFQ) — rfq-service không giữ cờ riêng.

Events:

| Event | Hướng | Ghi chú |
|---|---|---|
| `listing.changed` | product → rfq | Listing mới/sửa/mở lại/đóng → chấm lại |
| `rfq.listing_introduced` | rfq → conversation | Tạo tin giới thiệu; dedup theo `eventId` + UNIQUE `(rfqId, sellerOrganizationId)` |
| `contract.created` (+`rfqId`, `conversationId`) và các event kết thúc hợp đồng | contract → rfq | §5 |

Publish lên exchange `agricontract.rfq` (09/12/2026, quy ước `agricontract.<domain>`). `getRfqSummaryInternal` trả thêm `buyerOrganizationId` để conversation-service kiểm chủ RFQ (D150).

Queue theo pattern chuẩn: DLX riêng `agricontract.rfq.dlx`, `.dlq` + `DlqMonitor`; parse thủ công `Map<String,Object>`, `InvalidEventPayloadException` non-retryable.

## 7. Database (gợi ý)

`rfq`, `rfq_version` (nội dung từng phiên bản), `rfq_match`, `rfq_introduction` (UNIQUE `(rfq_id, seller_organization_id)`), `rfq_contract_link` (contractId, quantity, trạng thái), `processed_event`, `event_outbox`.

## 8. Known Limitations

- Không chia đơn tự động, không ưu tiên seller theo thứ tự.
- Chấm điểm dựa trên chất lượng **seller tự khai**; giám định thật chỉ xảy ra khi giao hàng.
- Trọng số và ngưỡng là quyết định sản phẩm của nhóm (D130), đổi thì tăng phiên bản luật chấm điểm.

## 9. Status

DESIGNED 02/12/2026 (D130). Code: Long.
