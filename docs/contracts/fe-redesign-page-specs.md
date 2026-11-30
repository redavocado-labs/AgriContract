# Đặc tả trang cho thiết kế lại FE (đi từ người dùng)

Đọc cùng `fe-redesign-api-map.md`. `*` = API/field planned, BE chưa có. Khi làm bản mẫu UI: vẽ đủ, dữ liệu giả. Khi code thật: ẩn khối khi thiếu dữ liệu.
Mỗi trang: **người dùng đang hỏi gì** → **5 giây đầu phải thấy gì** → **các khối theo thứ tự** (ghép API) → **nút chính** → **trạng thái đặc biệt**.

## Luật chung
1. Một trang trả lời một câu hỏi chính. Một nút chính, góc trên phải (mobile: dính đáy). Nút phá (rút, chấm dứt) nằm trong "⋯".
2. Nút hiện theo `availableActions`* của server. Trước khi có, gom mọi điều kiện vào một hàm, không rải trong component.
3. Câu đầu trang luôn nói **tới lượt ai, hạn khi nào** (`nextStep`*): "Chờ bạn ký", "Chờ bên bán cân hàng, còn 2 ngày".
4. Trước mọi nút ảnh hưởng tiền: nói ra số tiền (`quoteContractTerms`*, `outcomePreview`*). FE không tự nhân tiền.
5. Không hiện UUID, hash, "theo trạng thái máy chủ", "API chưa có". Kỹ thuật vào tab Nhật ký.
6. Tên người/doanh nghiệp luôn là link sang hồ sơ uy tín. Trạng thái luôn bằng chữ + màu, không chỉ màu.
7. Trang ghép nhiều API: khối nào lỗi thì khối đó báo + Thử lại, phần còn lại vẫn dùng được. Skeleton theo khối.
8. Trống thì nói vì sao và bước tiếp theo ("Chưa có hợp đồng. Tìm nguồn hàng →").
9. Danh sách: tìm, lọc, sắp xếp nằm trên URL; mặc định mới nhất hoặc gần hạn nhất; hiện tổng số.
10. Gửi lệnh xong ở lại trang tới khi server trả lời; báo rõ xong/chưa rõ/lỗi. Không cho rời trang khi đang gửi.
11. Dữ liệu cũ (không có `signedContentHash`) ẩn mặc định.

---
## BUYER

### B1. Trang chủ
Hỏi: *Hôm nay tôi phải làm gì? Bao nhiêu tiền đang bị giữ? Sắp có hàng về không?*
5 giây: số việc cần làm + việc gấp nhất.
1. **Việc của bạn**: thẻ có động từ ("Ký", "Cân nhận hàng"), hàng, đối tác, đếm ngược → mở đúng chỗ. `listMyContractTasks`*.tasks
2. Dải tiền: đang khoá, đã trả tháng này. `getMyEscrowSummary`*
3. 14 ngày tới: giao hàng, ngày khoá tiền. `.upcoming`
4. Đếm hợp đồng: đang chạy / chờ ký / tranh chấp → danh sách đã lọc. `.counts`
5. Giá tham khảo hôm nay + 30 ngày. `getPriceQuote`, `getPriceHistory`*
6. Thông báo mới. `listMyNotifications`*
Chưa đủ điều kiện giao dịch → thay khối 1 bằng **checklist**: xác minh email → nộp giấy tờ → chờ duyệt (`getMyProfile`, `listMyKycDocuments`*); đang bị khoá → ngày hết khoá.

### B2. Sàn
Hỏi: *Có gì hợp nhu cầu? Giá hời không? Người bán tin được không?*
5 giây: ô tìm, số kết quả, thẻ có ảnh và giá.
- Bộ lọc trái (mobile: ngăn kéo): tỉnh, loại, kèm số lượng (`facets`*), uy tín tối thiểu (ghi rõ "lọc trong trang này"). Chip bộ lọc + Xoá hết.
- Thẻ: ảnh (`imageUrls`*), tên, tỉnh; **giá + so giá tham khảo** "cao hơn 3%" (`referencePrice`*); còn bao nhiêu / tối thiểu; độ ẩm; ngày có hàng; người bán (`sellerOrgName`*) + điểm; nhãn rừng. Cả thẻ bấm được.
- Sắp xếp `sort`*. So sánh tối đa 3 thẻ (phía client). "Vừa xem" (localStorage).
- Giữ vị trí cuộn khi quay lại. Không kết quả → gợi ý bỏ lọc nào.

### B3. Chi tiết nguồn hàng
Hỏi: *Hàng thế nào, nguồn gốc thật không, bán uy tín không, mua thì tốn bao nhiêu?*
Trái: ảnh → chất lượng dạng bảng so với ngưỡng thường dùng → nguồn gốc (bản đồ nếu có, nhãn rừng **kèm câu giải thích**, kiểm ảnh/trích lục) → đóng gói, kho, ngày có hàng, chứng nhận ("bên bán tự khai").
Phải (dính): giá, so tham khảo, còn/tối thiểu, **ô nhập kg → tổng tiền + cọc + ngày khoá tiền** (`quoteContractTerms`*), nút **Gửi đề nghị**; dưới là thẻ người bán: điểm, hoàn thành, báo lỗi không thành, "đã làm với bạn n lần" (`completedWithViewer`*).
Cuối: hàng khác của người bán (`searchListings?sellerId`*), giá 30 ngày.
Không gửi được thì **nói lý do + cách gỡ** ngay tại nút.

### B4. Tạo đề nghị (3 bước, có Lưu nháp phía client)
1. Số lượng và lịch giao: gợi ý ngày hợp lệ; mỗi đợt hiện "khoá tiền ngày …"; cảnh báo khi đợt chưa khoá ngay lúc kích hoạt.
2. Giá, chất lượng, giám định. Mặc định điền sẵn; mục nâng cao gập lại (phạt, dung sai, cọc) kèm giải thích một câu.
3. Xem lại: bản tóm tắt đọc như người thường + tiền từng bên phải cọc.
Mỗi thay đổi gọi `quoteContractTerms`* (debounce); lỗi `problems` đặt cạnh đúng ô.

### B5. Hợp đồng của tôi
Hỏi: *Cái nào cần tôi?* Tab: **Cần bạn** (n) · Đang chạy · Chờ ký · Đã xong. Hàng: tên hàng, đối tác, giá trị, đợt x/y, hạn gần nhất, `nextStep`*. Tìm theo hàng/đối tác. Mobile: thẻ.

### B6. Chi tiết hợp đồng
Đầu trang: tên hàng · kg · đối tác + uy tín; trạng thái; câu `nextStep`; nút chính; "⋯".
Dải 4 số: tổng giá trị, cọc của bạn, đang khoá, hạn gần nhất (`amounts`*, `getContractEscrow`*).
Tab:
- **Tổng quan**: thanh tiến trình (Đề nghị → Ký → Cọc → Giao → Xong) có tích ai đã ký (`signedBy`*); đợt giao dạng thẻ; liên hệ đối tác khi đang chạy (`getCounterpartyContact`*).
- **Điều khoản**: dòng chính trước, đầy đủ sau; đang đàm phán thì **tô khác biệt so với lần trước** (`listContractTermsRevisions`*).
- **Tiền**: bảng cọc và từng đợt + chú giải ai giữ, khi nào trả.
- **Tài liệu**: `listContractFiles`* xem trước tại chỗ.
- **Nhật ký**: audit dịch ra câu tiếng Việt; hash ở đây.
Ký = hộp thoại: tóm tắt 5 dòng → tick → Gửi mã → 6 ô OTP, đếm ngược, gửi lại → "Bạn đã ký, chờ bên kia".

### B7. Đợt giao
Hỏi: *Giờ tôi làm gì, và bấm thì tiền đi đâu?*
Câu lượt + đếm ngược → so cân (cam kết → bán cân → mua cân, thanh trực quan) → ảnh hai bên xem to được → **hai lựa chọn kèm tiền**: "Xác nhận: bên bán nhận X, bạn được hoàn Y" / "Báo vấn đề: giữ tiền, giám định khoảng n ngày" (`outcomePreview`*).
Tranh chấp: thanh bước (Báo → Phản hồi → Giám định → Phán xử → Hết hạn phản đối) có ngày; biên bản xem trước; kết quả giải thích bằng lời.

## SELLER

### S1. Trang chủ
Như B1, thêm: đề nghị mới chờ trả lời, **tiền sắp về** (`nextPayouts`*), nguồn hàng sắp hết, lô cần bổ sung bằng chứng.

### S2. Nguồn hàng của tôi
Bảng: ảnh, tên, còn/tổng, giá so tham khảo, số đề nghị (`reservedOffers`*), trạng thái; lọc, tìm; hành động dòng: Sửa, Đóng, Xem như người mua. Nút **Đăng nguồn hàng**.

### S3. Đăng nguồn hàng (3 bước)
1. Chọn sản phẩm (`listMyProducts`*) hoặc tạo nhanh trong hộp thoại (kéo thả ảnh `uploadProductImage`*; không thấy ngành → đề xuất).
2. Lô (bản đồ nhỏ + nhãn), số lượng, giá (gợi ý giá tham khảo cạnh ô), chất lượng.
3. **Xem trước đúng như người mua thấy** → Đăng.

### S4. Lô đất
Danh sách + bản đồ cạnh nhau; lọc nhãn. Chi tiết lô (`getMyPlot`*): hình, nhãn + vì sao + làm gì tiếp, trích lục và ảnh xem được, kết luận operator, nguồn hàng đang dùng. Nhập KML: xem trước trên bản đồ, bảng từng lô được/không và lý do.

### S5. Hợp đồng, đợt giao
Như B5–B7, góc bên bán. Người mua lạ: thẻ uy tín người mua hiện **trước** khi trả lời đề nghị.

## CHUNG

### C1. Hồ sơ uy tín
Hỏi: *Làm ăn với người này có an toàn không?*
5 giây: điểm + **một câu** "12 hợp đồng hoàn thành, 1 lần vi phạm cách đây 8 tháng" + nhãn xác minh.
1. Số: hoàn thành (mua/bán), đối tác khác nhau, lần khoá, đã làm với bạn. 2. Biểu đồ 12 tháng. 3. Hoạt động gần đây (5). 4. Tỷ lệ báo lỗi không thành "X% (a/b lần)". 5. Lịch sử khoá. 6. "Điểm tính thế nào".
Chưa có lịch sử: nói "chưa có giao dịch", **không** hiện 0 điểm. Là hồ sơ mình: thêm cách cải thiện.

### C2. Đăng ký, tài khoản
Từng bước: vai → doanh nghiệp (loại hình*, MST*) → liên hệ → email OTP → giấy tờ (danh sách cần nộp, ví dụ ảnh đạt/không đạt) → "Đã gửi, thường duyệt trong … ". Bị từ chối: lý do ở đầu + sửa + nộp lại. Tài khoản: hồ sơ, giấy tờ, bảo mật.

### C3. Thông báo
Chuông có số; nhóm Hôm nay/Trước đó; mỗi dòng mở đúng màn; đánh dấu đã đọc.

### C4. Giá
Giá mới nhất, thay đổi, biểu đồ 30/90/365, bảng ngày; luôn ghi "tham khảo".

### C5. Trang chủ khách
Làm gì cho ai → 3 bước → nguồn hàng mới nhất thật (`searchListings`) → giá hôm nay → đăng ký. Không bịa số liệu.

## OPERATOR

### O1. Trang chủ
Hỏi: *Hàng đợi nào gấp?* Mỗi hàng đợi: số lượng + **cũ nhất bao lâu**. Ghép: `listPendingUsers`, `listPlotReviews`, `listCategoriesForReview`*, `listFailedMoneyLegs`*, đợt nộp tiền lỗi, Level 2.

### O2. Duyệt hồ sơ
Ba cột: hàng đợi (tìm, cũ nhất trước) · **xem giấy tờ to** · thông tin + cảnh báo trùng (`duplicateOf`*) + lịch sử quyết định*. Duyệt/Từ chối bằng phím tắt; mẫu lý do; xong tự sang hồ sơ kế.

### O3. Duyệt ngành hàng
Đề xuất, người đề xuất, **ngành gần giống** (tìm `q`*), số sản phẩm dùng*; duyệt kèm mặt hàng.

### O4. Review lô
Bản đồ hai lô chồng nhau, % chồng, bằng chứng xem tại chỗ, ghi chú, quyết định.

### O5. Tiền lỗi
Một bảng: loại, hợp đồng, hai bên, số tiền, lý do dịch ra lời, thử lần mấy; Thử lại từng dòng. Không có ô gõ mã.

## ARBITRATOR

### A1. Hàng đợi
Hàng: lý do, hàng hoá, hai bên, **tiền đang treo**, chờ bao lâu, hạn (`context`*). Lọc lý do, cũ nhất trước, vụ của tôi.

### A2. Hồ sơ vụ
Đọc từ trên xuống như một hồ sơ: tóm tắt 1 đoạn → so cân/chất lượng với **ngưỡng trong hợp đồng** (`getContractForArbitration`*) → bằng chứng hai bên song song → biên bản giám định → dòng thời gian → uy tín hai bên → kết quả tính sẵn và tiền → Duyệt.

## INSPECTOR

### I1. Vụ được giao
Thẻ: hàng, kg, kho, vấn đề, **còn mấy ngày** (`goods`*). Quá hạn lên đầu.
### I2. Nộp biên bản
Trái: cần kiểm gì, ngưỡng hợp đồng. Phải: nhập số, **báo đạt/không đạt ngay cạnh ô** (chỉ hiển thị), tải file, xem trước, xem lại rồi mới nộp. Sau nộp: xem lại biên bản của mình.

## ADMIN
Audit: lọc, đọc được bằng lời, nút kiểm chuỗi. Phân tích: khoảng thời gian, mỗi biểu đồ một câu kết luận. Tài khoản: tìm, đổi vai có xác nhận.

---
## Chưa chốt, đừng tự quyết
1. Cho hai bên xem SĐT/địa chỉ nhau khi hợp đồng đang chạy (`getCounterpartyContact`, cần đồng ý dữ liệu cá nhân).
2. Thời gian duyệt hồ sơ, giám định để ghi lên màn ("thường … ngày").
