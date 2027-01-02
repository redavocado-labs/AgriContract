---
name: consent-audit-phase2
description: "Rà soát 100% consent của AgriContract (02/12/2026): câu chữ người dùng thấy so với hành vi backend thật, bản ghi chấp thuận, luồng xử lý dữ liệu cá nhân còn thiếu căn cứ."
status: AUDITED — sửa spec trong #830, sửa code ở PR riêng (Kai, D136).
metadata:
  type: design
  phase: 2
  decisions: "D136; bussiness_logic_decisions.md §4"
  related: "contract-document-consent-phase2-design.md §4; user-service-phase2-design.md §12; data-governance-phase2-design.md"
---

## 1. Phạm vi và cách rà

Rà trên `main` (02/12/2026) và nhánh FE `feat/fe-redesign`:

- **Consent gắn hành động** của contract-service: 16 file câu chữ `backend/contract-service/src/main/resources/consent-statement/*.txt`, enum `ConsentActionType`, version trong `application.yml`, bản FE chép tay ở `frontend/src/features/contracts/api/capabilities.ts`, `milestones/lib/milestone-consent.ts`, `milestones/lib/dispute-consent.ts`.
- **Checkbox chỉ có ở FE**, không có bản ghi phía server.
- **Luồng xử lý dữ liệu cá nhân** chưa có căn cứ hoặc thông báo (Luật Bảo vệ dữ liệu cá nhân 91/2025/QH15; Nghị định 13/2023/NĐ-CP với phần còn hiệu lực).

Với mỗi consent đối chiếu ba thứ: câu người dùng thấy, việc backend thật sự làm, và bản ghi chấp thuận (ai, câu chữ nào, phiên bản, hash, lúc nào).

Mức: **OK** · **XONG** (đã sửa theo cột Việc; câu nguyên văn nằm ở `contract-service/src/main/resources/consent-statement/`) · **SỬA CÂU** (câu hứa khác việc hệ thống làm) · **SỬA CODE** (thiếu bản ghi hoặc thiếu kiểm) · **CHỐT** (cần Cường quyết).

## 2. Consent gắn hành động (contract-service)

| Mã (phiên bản) | Câu chữ nói gì | Backend làm gì | Mức | Việc |
|---|---|---|---|---|
| `SIGN_CONTRACT_AS_BUYER/SELLER` 1.0 | "ràng buộc **tôi** với tư cách bên mua/bán", ký bằng OTP | OTP + step-up + `ConsentEvidence`, khớp | **SỬA CÂU** (theo D132) | Bản 2.0 khi bên hợp đồng chuyển sang tổ chức: "…hiểu rằng việc ký có hiệu lực ràng buộc **[tên tổ chức]** mà tôi ký thay với tư cách [người đại diện theo pháp luật / người được ủy quyền theo giấy số …], và đồng ý ký bằng mã OTP gửi tới email của tôi." Áp cùng lúc code tổ chức, không trước |
| `CANCEL_ACTIVATION_AS_*` 1.0 | huỷ vì cọc chưa khoá, hoàn đúng chủ, không ai bị phạt, OTP | đúng D42 | OK | |
| `DECLARE_SELLER_WEIGHT_AS_SELLER` 1.0 | số cân thật, ảnh thật, chịu trách nhiệm | đúng; sửa được trong 1 tiếng (D75) mỗi lần là consent mới | OK | |
| `RECORD_BUYER_RECEIPT_AS_BUYER` 1.0 | số không sửa được sau khi gửi | đúng D76 | OK | |
| `CONFIRM_CLEAN_RECEIPT_AS_BUYER` 1.0 | "…không làm mất quyền khiếu nại hay giám định còn hiệu lực theo hợp đồng" | xác nhận sạch → đợt tất toán, **trên nền tảng không còn đường báo lỗi hay giám định** cho đợt đó | **XONG** (#849) | Bản 1.1: "…Sau khi xác nhận, đợt này được tất toán và không báo lỗi lại trên AgriContract được; quyền khiếu nại theo pháp luật ngoài nền tảng không bị ảnh hưởng." |
| `FLAG_MILESTONE_ISSUE_AS_BUYER` 1.1 | báo lỗi, tiền giữ lại, cam kết giữ riêng lô | đúng D80/D89 | OK | |
| `CONTEST_MILESTONE_FLAG_AS_SELLER` 1.0 | "bên không được kết quả giám định ủng hộ **chịu phí giám định**" | phí chỉ **ghi tên bên chịu** trên quyết định, nền tảng **không thu tiền** phí (D57 điểm 4) | **XONG** (#849) | Bản 1.1: "…bên không được kết quả giám định ủng hộ được ghi nhận là bên chịu phí giám định theo hợp đồng; AgriContract không thu khoản phí này." |
| `CLAIM_FORCE_MAJEURE_AS_SELLER` 1.1 | đúng D127 | khớp | OK | Bản 1.1 (#1026) chỉ đổi "Arbitrator" thành "Trọng tài của nền tảng" |
| `RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR` 1.1 | đúng D127/D129 | lưu cùng quyết định | OK | Bản 1.1 (#1026) chỉ đổi "một Arbitrator khác" thành "một Trọng tài khác của nền tảng" |
| `CONCEDE_DISPUTE_AS_BUYER/SELLER` 1.0 | con số, không làm lại được, huỷ giám định; seller: chịu phạt + khoá nếu có lỗi | thêm: **kết thúc sau khung miễn phí 4 giờ → bên nhận thua chịu phí giám định** (D57) — câu 1.0 không nói | **XONG** (#849) | Bản 1.1 thêm: "Nếu giám định đã được giao quá 4 giờ, hoặc đã làm mà chưa kết luận được, tôi được ghi nhận là bên chịu phí giám định; AgriContract không thu khoản phí này." (luôn hiện, một phiên bản) |
| `SETTLE_DISPUTE_AS_*` 1.0 | không bên nào có lỗi | thêm: **sau khung 4 giờ bên đã yêu cầu giám định chịu phí** (D57) | **XONG** (#849) | Bản 1.1 thêm: "Khi thoả thuận có hiệu lực, nếu giám định đã được giao quá 4 giờ thì bên đã yêu cầu giám định (bên bán, nếu hệ thống tự yêu cầu) được ghi nhận là bên chịu phí giám định; nếu giám định đã làm mà chưa kết luận được thì phí được ghi nhận chia đôi; AgriContract không thu khoản phí này." |

**FE chép tay câu chữ** (3 file nêu ở §1). Hiện khớp từng chữ với server, nhưng mỗi lần đổi phiên bản phải sửa hai nơi và dễ lệch: server tính hash trên câu của server, người dùng lại đọc câu của FE. **SỬA CODE:** thêm API đọc câu chữ consent hành động đang hiệu lực (contract-service, cùng dạng `getConsentStatement` của user-service) và FE chỉ hiện câu do server trả; biến như `[X]` do FE điền từ số server trả.

## 3. Checkbox chỉ có ở FE — không có bản ghi

| Chỗ | Hiện trạng | Mức | Việc |
|---|---|---|---|
| Đề nghị / xác nhận **chấm dứt theo thoả thuận** (D105) | FE có checkbox, server **không** ghi consent, không OTP, trong khi §4 consent design xếp tầng cao | **SỬA CODE — đã chốt D137** | Đề nghị: `PROPOSE_MUTUAL_TERMINATION`, tầng vận hành (checkbox có bản ghi). Xác nhận: `CONFIRM_MUTUAL_TERMINATION`, tầng cao (checkbox + đăng nhập mới + OTP) qua `confirmMutualTerminationInitiate` → `confirmMutualTermination` có OTP |
| **Chấm dứt do vi phạm** | FE checkbox "Tôi hiểu hậu quả tiền…", server không ghi | **SỬA CODE — đã chốt D137** | `TERMINATE_FOR_BREACH`, tầng cao (OTP) qua `executeTerminationInitiate` → `executeTermination` có OTP |
| Xác nhận **thay thế hợp đồng** | Đi qua ký bản nháp mới (`SIGN_CONTRACT` + OTP) | OK | |
| **Rút offer** (D43) | không checkbox, có hộp xác nhận | OK (đúng design: không hệ quả tiền) | |

## 4. Consent bật/tắt — chưa có (đã spec ở user-service §12)

| Mã | Hiện trạng | Việc |
|---|---|---|
| `TERMS_OF_USE` | **Không có** bước chấp thuận Điều khoản sử dụng + Quy chế ở đăng ký | Thêm vào trang đăng ký (Keycloak theme) hoặc màn đầu sau đăng nhập; chặn dùng tiếp khi chưa đồng ý phiên bản đang hiệu lực |
| `RFQ_AUTO_INTRODUCTION`, `LISTING_AUTO_INTRODUCTION`, `SHARE_ORIGINAL_DOCUMENTS` | Tính năng mới, làm cùng sổ consent | Theo user-service §12 |

## 5. Luồng xử lý dữ liệu cá nhân còn thiếu căn cứ hoặc thông báo

Căn cứ đề xuất là ý kiến sản phẩm; điều khoản chính thức cần pháp chế duyệt.

| Luồng | Dữ liệu cá nhân | Hiện trạng | Căn cứ đề xuất | Việc |
|---|---|---|---|---|
| Đăng ký + KYC | CCCD, giấy phép, SĐT, địa chỉ người đại diện | Không có thông báo mục đích, người được xem, thời hạn lưu | Thực hiện hợp đồng dịch vụ + nghĩa vụ xác minh; phải thông báo | Thông báo xử lý dữ liệu nằm trong `TERMS_OF_USE` (mục KYC) + dòng nhắc ngay ở form upload |
| Xem liên lạc bên kia (`getCounterpartyContact`, planned) | SĐT, địa chỉ | Đã chốt (D186, 01/01/2027): không cần dòng đồng ý riêng | Thực hiện hợp đồng (giao hàng), chỉ khi ACTIVE, ghi log | Ghi rõ trong `TERMS_OF_USE`; giữ giới hạn "chỉ khi ACTIVE + ghi log mỗi lần đọc" |
| Giấy tờ lô đất (trích lục, sổ đỏ, công văn) | Tên, số giấy tờ của người đứng tên (có thể không phải seller) | Seller bấm upload là xong, không có cam kết về người thứ ba | Seller cam kết đã được người đứng tên đồng ý | Dòng cam kết bắt buộc ở form upload (consent hành động `UPLOAD_THIRD_PARTY_DOCUMENT`, tầng vận hành); chia sẻ cho buyer chỉ qua `SHARE_ORIGINAL_DOCUMENTS` |
| Ảnh thực địa (UC11) | Vị trí GPS + thời điểm chụp | Không có thông báo | Thực hiện dịch vụ xác minh lô | Dòng thông báo ở nút chụp: "Ảnh và vị trí GPS được lưu làm bằng chứng của lô" |
| Chat (conversation-service) | Nội dung trao đổi, tên người gửi | Mới | Thực hiện dịch vụ; lưu làm bằng chứng | Câu cố định ở khung chat: tin không sửa/xoá được, OPERATOR/ARBITRATOR chỉ đọc khi tranh chấp |
| Analytics lưu toàn bộ event thô (`analytics_ingested_event`) | `buyerId`/`sellerId`, giá, lượng | Thời hạn **đã có** ở data-governance §8 (2 năm, 29/11/2026) nhưng **chưa có job xoá** | Lợi ích hợp pháp (thống kê) | Viết job xoá khi quá hạn |
| Gửi hồ sơ cho tổ chức giám định Level 2 qua email | Tên tổ chức, thông tin hợp đồng, liên lạc | Có trong hợp đồng đã ký (`level2InspectorOrg`) | Thực hiện hợp đồng | OK — ghi trong `TERMS_OF_USE` |
| Uy tín công khai cho đối tác | Lịch sử khoá | Đã authenticated (gateway §3.2), từ D132 theo tổ chức | Điều khoản sử dụng | Ghi ở `terms-of-use.md` Điều 7 |
| Chuỗi hash bất biến | Định danh trong bản ghi | data-governance §6 đã xử lý (băm/tách định danh) | | OK |
| Thông báo cho người đại diện theo pháp luật không có tài khoản | Email/SĐT do nhân viên khai | Mới (D132) | Lợi ích hợp pháp của tổ chức (chống ủy quyền giả) | Thông báo đầu tiên ghi rõ vì sao nhận được thư + cách yêu cầu ngừng |

## 6. Kế hoạch sửa

**Trong #830 (spec, đã làm):** sổ consent (user-service §12), mã `TERMS_OF_USE`/`RFQ_AUTO_INTRODUCTION`/`LISTING_AUTO_INTRODUCTION`/`SHARE_ORIGINAL_DOCUMENTS`, báo cáo này.

**PR code riêng (Kai làm, D136 — kể cả service teammate), sau khi #830 merge:**
1. contract-service: câu chữ bản mới — `CONFIRM_CLEAN_RECEIPT` 1.1, `CONTEST_MILESTONE_FLAG` 1.1, `CONCEDE_DISPUTE` 1.1, `SETTLE_DISPUTE` 1.1; API đọc câu chữ consent hành động; FE bỏ câu chép tay.
2. contract-service + FE + notification: consent chấm dứt theo D137 (§3), 2 mục đích OTP mới `CONFIRM_MUTUAL_TERMINATION`, `TERMINATE_FOR_BREACH`. Câu chữ đề xuất 1.0:
   - `PROPOSE_MUTUAL_TERMINATION`: "Tôi đề nghị chấm dứt hợp đồng có mã vân tay hiển thị bên dưới theo thoả thuận. Tôi hiểu đề nghị chỉ có hiệu lực khi bên kia xác nhận trong 3 ngày làm việc; khi đó các đợt chưa tất toán dừng lại, tiền cọc hoàn về đúng chủ, tiền các đợt đã khoá chưa cân hoàn bên mua, không bên nào bị phạt hay khoá uy tín."
   - `CONFIRM_MUTUAL_TERMINATION`: "Tôi đồng ý chấm dứt hợp đồng có mã vân tay hiển thị bên dưới theo đề nghị của bên kia: các đợt chưa tất toán dừng lại, tiền cọc hoàn về đúng chủ, tiền các đợt đã khoá chưa cân hoàn bên mua, không bên nào bị phạt hay khoá uy tín. Tôi hiểu việc này không làm lại được và đồng ý xác nhận bằng mã OTP gửi tới email của tôi."
   - `TERMINATE_FOR_BREACH`: "Tôi yêu cầu chấm dứt hợp đồng có mã vân tay hiển thị bên dưới do bên kia vi phạm theo quyết định đã có hiệu lực. Tôi hiểu bên vi phạm mất toàn bộ tiền cọc và chịu phạt theo hợp đồng, tiền cọc của tôi được hoàn, tiền các đợt đã khoá chưa cân hoàn bên mua, việc này không làm lại được, và đồng ý xác nhận bằng mã OTP gửi tới email của tôi."
   - **Bản 1.1 (03/01/2027, D190):** `PROPOSE_MUTUAL_TERMINATION` và `CONFIRM_MUTUAL_TERMINATION` thêm một câu ngay sau "không bên nào bị phạt hay khoá uy tín": "Hồ sơ giao thiếu hoặc không giao hàng chưa có kết luận cũng được đóng lại, không bên nào được nhận tiền phạt từ hồ sơ đó." Với bản đề nghị: "… cũng được đóng lại khi bên kia xác nhận, …".
3. user-service: sổ consent + `TERMS_OF_USE` ở đăng ký.
4. product-service + FE: cam kết người thứ ba khi upload giấy tờ lô; thông báo GPS ở ảnh thực địa.
5. analytics: job xoá `analytics_ingested_event` quá thời hạn ở data-governance §8.
6. `SIGN_CONTRACT` 2.0: làm cùng code đổi bên hợp đồng sang tổ chức (Cường).
