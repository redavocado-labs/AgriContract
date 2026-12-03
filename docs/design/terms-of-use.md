---
name: terms-of-use
description: "Điều khoản sử dụng nền tảng AgriContract — văn bản người dùng đồng ý (consent TERMS_OF_USE, D136), hiển thị ở trang /terms; hợp đồng mẫu 2.0 dẫn chiếu văn bản này."
status: Phiên bản 2026.12 — nguồn chữ cho trang /terms (FE) và statement TERMS_OF_USE (user-service, #851).
metadata:
  type: design
  phase: 2
  owner: Cường
  decisions: "D13, D42, D43, D82, D92, D114, D120, D131, D132, D136, D139, D141, D142, D143, D144, GB-50"
  related: "contract-document-consent-phase2-design.md §5c; user-service-phase2-design.md §12; data-governance-phase2.md §8; consent-audit-phase2.md"
---

# Điều khoản sử dụng nền tảng AgriContract

Phiên bản **2026.12**. Văn bản này điều chỉnh quan hệ giữa người dùng và nền tảng. Quan hệ mua bán giữa hai bên do hợp đồng hai bên ký điều chỉnh. Hợp đồng mẫu `VN_COFFEE_B2B` 2.0 dẫn chiếu văn bản này với tên "Điều khoản sử dụng nền tảng AgriContract".

Phần cuối có bảng nguồn để team kiểm từng điều. Trang `/terms` chỉ hiển thị phần thân, không hiển thị bảng nguồn.

---

## Điều 1. Nền tảng làm gì

1.1. AgriContract là nền tảng để tổ chức thu mua và hợp tác xã, nhà cung cấp cà phê trong nước tìm nguồn hàng, đàm phán, ký và thực hiện hợp đồng mua bán cà phê nhân giao theo từng đợt.

1.2. Nền tảng không phải bên mua, cũng không phải bên bán. Nền tảng không đánh giá giá cả có hợp lý hay không. Giá tham khảo trên nền tảng chỉ để tham khảo và luôn ghi rõ nguồn.

1.3. Nền tảng không giữ tiền của người dùng và không phải ví điện tử. Tiền nằm trong tài khoản ngân hàng đứng tên tổ chức. Khi hợp đồng cần khoá tiền (tiền cọc, tiền từng đợt), khoản tiền được chuyển sang tài khoản ký quỹ. Khoản đó chỉ được trả cho bên nhận hoặc hoàn lại theo kết quả thực hiện hợp đồng.

1.4. Ở phiên bản thử nghiệm, ngân hàng là ngân hàng giả lập và không có tiền thật được chuyển. Việc tra tên chủ tài khoản cũng là giả lập.

## Điều 2. Tài khoản và tổ chức

2.1. Bên mua và bên bán là **tổ chức**. Mỗi người dùng đăng nhập bằng tài khoản cá nhân và hoạt động trong một tổ chức. Tổ chức giao cho từng thành viên các quyền: giao dịch, ký hợp đồng, quản trị tổ chức.

2.2. Để được giao dịch, tổ chức phải nộp hồ sơ: mã số thuế, giấy tờ pháp lý, người đại diện, tài khoản ngân hàng đứng tên tổ chức. Nhân viên vận hành của nền tảng duyệt hồ sơ này. Nếu người dùng đồng ý, nền tảng tra mã số thuế qua dịch vụ tra cứu bên ngoài để đối chiếu tên và trạng thái doanh nghiệp. Kết quả tra cứu không thay cho việc nhân viên duyệt.

2.3. Người mua và người bán phải xác minh số điện thoại bằng mã OTP trước khi nộp hồ sơ. Mỗi số điện thoại chỉ gắn với một tài khoản.

2.4. Người ký hợp đồng phải là người đại diện theo pháp luật của tổ chức hoặc người được tổ chức ủy quyền bằng văn bản. Căn cứ ký được lưu kèm chữ ký. Một chữ ký đã hợp lệ không mất hiệu lực khi người ký sau đó mất quyền ký.

2.5. Mất quyền dùng tài khoản:
- Còn số điện thoại nhưng mất email: người dùng xác thực bằng OTP gửi về số điện thoại, khai email mới rồi xác thực email đó, sau đó dùng lại tài khoản ngay. Chỉ đổi được email qua cách này.
- Mất cả email lẫn số điện thoại: người dùng nộp yêu cầu khôi phục kèm giấy tờ tùy thân (và giấy đăng ký doanh nghiệp nếu là tổ chức). Nhân viên vận hành duyệt, sau đó có 2 ngày làm việc chờ. Thông báo được gửi tới email cũ, số điện thoại cũ và các thành viên khác của tổ chức. Nếu có người báo "Không phải tôi", việc khôi phục dừng lại để nhân viên xem lại. Trong thời gian chờ, tài khoản không ký được hợp đồng.

2.6. Tài khoản vẫn giữ nguyên hợp đồng và lịch sử sau khi khôi phục.

## Điều 3. Nhân viên nền tảng

3.1. Nền tảng có ba loại nhân viên, mỗi loại chỉ làm đúng việc của mình:
- **Vận hành:** duyệt hồ sơ, tiếp nhận báo cáo giám định, xử lý sự cố kích hoạt và khoá tiền.
- **Trọng tài:** ra các quyết định có hậu quả về tiền hoặc uy tín, gồm quy lỗi vi phạm và chấp nhận sự kiện bất khả kháng.
- **Quản trị:** quản trị hệ thống và tài khoản nhân viên.

3.2. Nhân viên quản trị không làm thay việc của vận hành hay trọng tài. Người làm vận hành không đồng thời làm trọng tài.

3.3. Giám định viên độc lập lấy mẫu và lập báo cáo giám định. Giám định viên phải còn hạn giấy phép thì mới được giao việc.

## Điều 4. Tìm nguồn hàng, chào giá và trao đổi

4.1. Bên mua đăng yêu cầu mua. Bên bán đăng hàng. Nếu hai bên đã bật tuỳ chọn nhận giới thiệu tự động, nền tảng chấm điểm mức phù hợp và giới thiệu cho nhau.

4.2. Chào giá (offer) chưa đủ hai chữ ký sẽ tự hết hạn sau 5 ngày làm việc kể từ lần sửa điều khoản gần nhất, hoặc sớm hơn nếu bên mua chọn thời hạn ngắn hơn. Khi hết hạn, chào giá được rút như khi rút thông thường: không phạt, không ảnh hưởng uy tín.

4.3. Bên gửi chào giá được rút khi hợp đồng chưa có chữ ký thứ hai. Rút chào giá không phát sinh chế tài.

4.4. Tin nhắn giữa hai bên **không ràng buộc**. Chỉ điều khoản trong hợp đồng có hiệu lực. Muốn đổi giá hoặc khối lượng thì phải sửa điều khoản hợp đồng. Tin nhắn được lưu làm bằng chứng và không ai sửa hay xoá được. Nhân viên chỉ được đọc tin nhắn khi có tranh chấp, và mỗi lần đọc đều được ghi lại.

4.5. Với giao dịch được kết nối qua nền tảng, hai bên không được dùng thông tin liên lạc có được trên nền tảng để mua bán ngoài nền tảng nhằm né hợp đồng.

## Điều 5. Ký và kích hoạt hợp đồng

5.1. Mỗi lần xác nhận (ký, xác nhận nhận hàng, chấm dứt...) có câu chữ riêng cho đúng hành động đó và được lưu cùng hành động.

5.2. Hai bên ký bằng mã OTP trên cùng một bản điều khoản. Bản điều khoản có một "mã vân tay" (mã băm) để chứng minh hai chữ ký cùng ký đúng một nội dung. Sau chữ ký đầu tiên, điều khoản không sửa được nữa, trừ khi huỷ hết chữ ký và ký lại từ đầu.

5.3. Ký xong là hợp đồng đã hình thành. Hợp đồng **chỉ bắt đầu thực hiện** khi tiền cọc đã khoá đủ. Nếu khoá cọc không thành, hai bên có thể cùng huỷ việc kích hoạt; một bên tự huỷ được sau thời hạn ghi trong hợp đồng, tính từ lần khoá không thành đầu tiên.

5.4. Bản PDF hợp đồng và các văn bản xuất ra khỏi nền tảng (sao kê, bảng kê, gói bằng chứng) được ký số bằng khoá của nền tảng. Dấu vân tay của chứng thư được công bố để người nhận đối chiếu. Chữ ký số này cho biết văn bản có bị sửa sau khi xuất hay không. Nó không phải chữ ký số do tổ chức chứng thực cấp.

## Điều 6. Giao hàng, tiền từng đợt và tranh chấp

6.1. Tiền của mỗi đợt được khoá trước ngày giao theo lịch. Bên bán chỉ phải giao một đợt sau khi tiền của đợt đó đã khoá. Nếu khoá tiền chậm, hạn giao lùi theo.

6.2. Bên bán ghi nhận cân giao, rồi bên mua ghi nhận cân nhận và xác nhận hàng đạt hoặc báo lỗi trong thời hạn ghi trong hợp đồng. Hết hạn mà bên mua không làm gì thì đợt đó được coi là đã xác nhận. Khối lượng và chất lượng đo theo ngưỡng và phương pháp ghi trong phụ lục chất lượng của hợp đồng.

6.3. **Một lời cáo buộc không bao giờ tự làm ai mất tiền hay mất uy tín.** Tiền phạt, mất cọc và trừ uy tín chỉ xảy ra khi có quyết định quy lỗi cuối cùng: do hệ thống tự xác định với các lỗi khách quan (ví dụ quá hạn), hoặc do trọng tài quyết định.

6.4. Khi có bất đồng về khối lượng hoặc chất lượng, hai bên có thể tự thoả thuận. Nếu không thoả thuận được, giám định viên độc lập đến lấy mẫu và lập báo cáo. Bên thua chịu chi phí giám định. Giám định lại ở cấp cao hơn (Level 2) chỉ có khi một bên phản đối quyết định dựa trên báo cáo giám định ban đầu và hợp đồng đã ghi tên tổ chức giám định cho cấp này.

6.5. Sau khi có quyết định quy lỗi kèm chế tài, bên bị quy lỗi có **2 ngày làm việc** để phản đối. Hết thời hạn này quyết định mới được thực hiện. Vi phạm ở cấp toàn hợp đồng thì không có bước phản đối này.

6.6. Phạt vi phạm theo mức ghi trong hợp đồng, tính trên giá trị phần nghĩa vụ bị vi phạm, và không vượt quá 8% giá trị đó (Điều 301 Luật Thương mại). Tiền cọc thực hiện theo Điều 328 Bộ luật Dân sự.

6.7. Bên gặp sự kiện bất khả kháng phải báo trong thời hạn (tính bằng ngày làm việc) ghi trong hợp đồng; báo muộn thì phải nêu lý do. Trọng tài quyết định có chấp nhận hay không. Nếu một bên phản đối, một trọng tài khác sẽ xem lại.

6.8. Hợp đồng chỉ được đóng (hoàn tất hoặc chấm dứt) sau khi mọi khoản tiền đã xử lý xong và số tiền còn khoá của hợp đồng bằng 0.

## Điều 7. Uy tín

7.1. Điểm uy tín được tính từ các sự kiện hoàn thành hợp đồng và tranh chấp đã có kết luận. Hai bên xem được điểm của đối tác trước khi ký.

7.2. Uy tín chỉ bị trừ, và tài khoản chỉ bị hạn chế giao dịch, khi có quyết định quy lỗi cuối cùng theo khoản 6.3. Lịch sử uy tín chỉ được ghi thêm, không bị sửa hay xoá.

## Điều 8. Các tuỳ chọn đồng ý

8.1. Đồng ý với Điều khoản sử dụng là bắt buộc để dùng nền tảng. Các mục sau là tuỳ chọn, mặc định **tắt**, và có thể bật hoặc rút lại bất cứ lúc nào trong hồ sơ tổ chức:
- tra mã số thuế qua dịch vụ bên ngoài;
- nhận giới thiệu tự động theo yêu cầu mua;
- cho giới thiệu tự động hàng đang đăng bán;
- chia sẻ bản gốc giấy tờ vùng trồng trong hợp đồng.

8.2. Rút lại một mục đồng ý chỉ áp dụng từ lúc rút. Việc đã làm trước đó vẫn giữ nguyên. Mỗi lần bật hoặc rút đều được ghi lại: ai làm, lúc nào, câu chữ và phiên bản đã hiển thị.

8.3. Kết quả sàng lọc EUDR chỉ hỗ trợ việc thẩm định nguồn gốc, không thay cho xác nhận tuân thủ pháp lý.

## Điều 9. Dữ liệu và bằng chứng

9.1. Nền tảng chỉ dùng dữ liệu vào việc vận hành giao dịch và giải quyết tranh chấp. Thông tin liên lạc (số điện thoại, địa chỉ) của bên kia chỉ hiển thị khi hợp đồng đang thực hiện, để phục vụ giao hàng.

9.2. Các sự kiện quan trọng (ký, khoá tiền, quyết định, đồng ý) được ghi vào nhật ký kiểm toán. Mỗi bản ghi nối với bản ghi trước bằng mã băm, nên sửa bất kỳ bản ghi nào cũng bị phát hiện.

9.3. Thời hạn lưu dữ liệu:

| Dữ liệu | Thời hạn lưu |
|---|---|
| Hợp đồng, chữ ký, bằng chứng thực hiện | 10 năm sau khi hợp đồng đóng |
| Sổ tiền | 10 năm |
| Hồ sơ định danh, giấy ủy quyền | 5 năm sau khi quan hệ chấm dứt |
| Thông tin liên lạc của tài khoản đã đóng | ẩn danh hoá sau 5 năm |
| Nhật ký kiểm toán | lâu dài, chỉ chứa mã băm và mã định danh, không chứa thông tin cá nhân |

Yêu cầu xoá dữ liệu không áp dụng cho dữ liệu gắn với hợp đồng và sổ tiền trong thời hạn lưu.

## Điều 10. Thay đổi điều khoản

10.1. Mỗi khi có phiên bản điều khoản mới, người dùng phải đồng ý lại mới được tiếp tục dùng nền tảng.

10.2. Hợp đồng đã ký vẫn thực hiện theo điều khoản đã chụp lúc ký, kể cả các thời hạn ghi trong hợp đồng. Phiên bản điều khoản mới không làm thay đổi hợp đồng đã ký.

---

## Nguồn (cho team, không hiển thị ở /terms)

| Điều | Căn cứ |
|---|---|
| 1.1–1.2 | product scope (project overview); D13; pricing ghi nguồn |
| 1.3–1.4 | D142 (không ví, tài khoản tổ chức, ký quỹ chung, bank mock, Known Limitation tra tên) |
| 2.1–2.2 | D132; D133 + consent `TAX_LOOKUP` (Casso không bỏ qua OPERATOR) |
| 2.3, 2.5–2.6 | D141 (SĐT bắt buộc BUYER/SELLER, 1 SĐT 1 tài khoản, 2 luồng khôi phục, 2 ngày làm việc, "Không phải tôi") |
| 2.4 | D132 (basis LEGAL_REPRESENTATIVE / AUTHORIZATION_LETTER; chữ ký không bị vô hiệu ngược) |
| 3 | CLAUDE.md role rules; data-governance §5.4 (không fallback, tách OPERATOR/ARBITRATOR); D141 (hạn giấy phép INSPECTOR) |
| 4.1 | D130, consent `RFQ_AUTO_INTRODUCTION` / `LISTING_AUTO_INTRODUCTION` |
| 4.2–4.3 | D139; D43 |
| 4.4–4.5 | D131 |
| 5.1 | contract-document-consent §4 (consent gắn hành động, D136 loại a) |
| 5.2–5.3 | state machine `SIGNED` ≠ `ACTIVE`; D42 (huỷ kích hoạt); D143 (thời hạn trong snapshot) |
| 5.4 | D141 (ký PDF/CMS), D140 (không CA giả lập) |
| 6.1 | D64 (`fundingLeadBusinessDays`), funding projection |
| 6.2 | D76, D82, D92; D144 |
| 6.3 | CLAUDE.md "Cáo buộc không bao giờ gây hậu quả tiền/uy tín" |
| 6.4 | D114 (Level 2), LOSER_PAYS |
| 6.5 | GB-50; breach cấp contract không contest |
| 6.6 | mẫu 2.0 (LTM Điều 301, BLDS Điều 328) |
| 6.7 | D120 |
| 6.8 | invariant terminal: tổng lock = 0 |
| 7 | reputation design (lock ledger insert-only, score tính lại được) |
| 8 | D136, user-service §12 (mặc định tắt trừ TERMS_OF_USE) |
| 9.1 | consent-audit (`getCounterpartyContact` chỉ khi ACTIVE) |
| 9.2–9.3 | audit hash chain; data-governance §6, §8 |
| 10 | user-service §12 (đồng ý lại khi có phiên bản mới); D143 (snapshot) |
