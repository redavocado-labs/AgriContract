# Demo AgriContract

Mọi thứ phục vụ demo và ST nằm ở thư mục này.

| Lệnh | Làm gì |
|---|---|
| `bash demo/reset.sh` | **Xoá sạch** DB của stack demo (cả Keycloak, MinIO, RabbitMQ, MailHog), dựng lại, seed lại. Mất 6–10 phút |
| `bash demo/up.sh` | Bật stack, **giữ** dữ liệu. Seed API tự bỏ qua nếu đã có data |
| `bash demo/actors.sh [actor…]` | Mở mỗi actor 1 cửa sổ Firefox riêng |
| `node demo/seed/seed-demo-data.mjs` | Chỉ chạy seed qua API (stack đã lên, DB trống) |
| `SEED_ONLY=dispute,force-majeure node demo/seed/seed-demo-data.mjs` | Thêm lại 1 hợp đồng tranh chấp / bất khả kháng trên data đang có (dùng xong muốn tập lại) |
| `python3 demo/files/make-demo-files.py` | Sinh lại file upload trong `demo/files/` |

Dữ liệu seed:
- **SQL**, file `backend/scripts/seed/01-product-db.sql` và `02-user-db.sql`: chỉ hồ sơ 11 tài khoản, 3 tổ chức (buyer1, seller1, seller2; id cố định) và 1 ngành Cà phê. CI `e2e.yml` cũng dùng 2 file này, nên giữ ở `backend`.
- **API**, file `demo/seed/seed-demo-data.mjs`: mọi thứ còn lại, đi đúng luồng thật để các service khớp nhau (kiểm tra rừng, ký OTP, khoá tiền, ledger, quét virus file).

Giấy tờ mang dấu dữ liệu demo, dùng tên và số hiệu giả định. [Nguồn ảnh thực địa và sự cố](assets/CREDITS.md) ghi tác giả, địa điểm gốc và giấy phép.

| Khi trình diễn | Chọn file trong `demo/files/` |
|---|---|
| Cân giao nhận | Thư mục `3-giao-hang-sach/` có cặp phiếu 2.000 kg cho HĐ #1 và 1.000 kg cho HĐ #2. Biên bản nhập kho đối chiếu với cặp 1.000 kg. |
| Tranh chấp số lượng | HĐ #6 dùng bộ Cư M’gar ngay trong `4-tranh-chap/`. HĐ #2 dùng phiếu và báo cáo Ea Tu trong thư mục con `ea-tu/`. Bên mua có thể bổ sung biên bản kiểm đếm và ảnh bao. |
| Giám định cấp 2 | OPERATOR chọn `4-tranh-chap/level-2-ket-qua-do-lai.pdf` khi nhập thủ công kết quả của một yêu cầu cấp 2 đang mở. |
| Bất khả kháng | Bảng kê tồn kho ghi 1.000 kg còn có thể giao trong đợt cam kết 3.000 kg của HĐ #7. |
| Kiểm tra ảnh thực địa | Trên lô HIGH_RISK, hai JPEG trong `6-tep-bi-tu-choi/` minh hoạ lỗi thiếu GPS và vị trí ngoài lô. |

## Dữ liệu có sẵn sau khi seed

| Tài khoản (mật khẩu `pass123`) | Hồ sơ |
|---|---|
| `buyer1` | Công ty TNHH Xuất khẩu Cà phê Tây Nguyên, Q.7, TP.HCM (Trần Minh Khoa) |
| `seller1` | HTX Nông nghiệp Dịch vụ Cà phê Ea Tu, Buôn Ma Thuột (Y Bhin Niê) |
| `seller2` | Hộ kinh doanh Cà phê Cư M'gar (Nguyễn Văn Thành) |
| `inspector1` | Công ty CP Giám định Cà phê và Hàng hóa Đắk Lắk |
| `operator1`, `arbitrator1`, `admin1` | Ban Vận hành / Ban Trọng tài / Quản trị hệ thống AgriContract |
| `inspector2` | Công ty TNHH Kiểm định Nông sản Buôn Ma Thuột — giám định viên thứ hai, để giao lại khi inspector1 trễ hạn |
| `operator2`, `arbitrator2` | Người thứ hai của Ban Vận hành / Ban Trọng tài: duyệt 2 người (hồ sơ tổ chức, quyền ký) và xét lại bởi Arbitrator khác (phản đối quyết định vi phạm D125, bất khả kháng D127) |

- **Sản phẩm + listing:** 13 listing Robusta của seller1/seller2, gồm sàng 14/16/18, xô, honey, phơi giàn, quả chín và các lô tuyển. Hai seller có nhiều mức giá, sản lượng và trạng thái giao dịch.
- **Lô đất:** 4 lô dùng cho listing và 10 lô HIGH_RISK đang chờ OPERATOR review, kèm trích lục địa chính; lô Hộ Y Thắng Mlô có thêm 2 ảnh thực địa có GPS.
- **Hợp đồng (đều với buyer1):**

| # | Seller | Trạng thái | Dùng để |
|---|---|---|---|
| 1 | seller1 | `SETTLED` | Xem hợp đồng đã xong, ledger, audit |
| 2 | seller1 | `ACTIVE`: đợt 1 `SETTLED`, đợt 2 `IN_PROGRESS` (đã khoá tiền), đợt 3 chờ | Demo giao hàng / tranh chấp **trực tiếp** trên đợt 2 |
| 3 | seller1 | `NEGOTIATING` (seller đã sửa giá) | Demo thương lượng → ký |
| 4 | seller2 | `OFFERED` | seller2 nhận đề nghị |
| 5 | seller2 | `WITHDRAWN` | Rút đề nghị |
| 6 | seller2 | Đợt 1 `CONTESTED`, **biên bản giám định 1.5 đã nộp** | ARBITRATOR mở case thấy `computedResolution` + file biên bản |
| 7 | seller1 | Đợt 1 chờ xét **bất khả kháng** (xác nhận UBND + ảnh kho ngập) | ARBITRATOR `/disputes/force-majeure` |

**Vai trò nào thấy file nào:** OPERATOR → trích lục + ảnh thực địa (plot review). INSPECTOR → biên bản đã nộp (HĐ 6). ARBITRATOR → phiếu cân 2 bên, ảnh bao rách, bằng chứng bổ sung, biên bản (HĐ 6), bằng chứng bất khả kháng (HĐ 7). BUYER/SELLER → chứng từ trên đợt của hợp đồng mình.

**Chưa nộp được giấy tờ KYC** (giấy phép kinh doanh, CCCD, giấy uỷ quyền): BE chưa có API upload (#748). File đã sẵn trong `demo/files/1-dang-ky-tai-khoan/` để upload tay khi #748 xong.

## Chuẩn bị (5 phút trước giờ demo)

```bash
bash demo/reset.sh -y     # nếu muốn dữ liệu sạch; không thì bash demo/up.sh
bash demo/actors.sh
```

Xếp cửa sổ: trái = BUYER, phải = SELLER, tab dưới = OPERATOR / INSPECTOR / ARBITRATOR / ADMIN. Mở thêm **MailHog http://localhost:8025** để lấy OTP.
Ảnh thực địa trong `demo/files/2-lo-dat/` có GPS của lô `lo-HIGH_RISK.kml` và chỉ hợp lệ **7 ngày** kể từ lúc sinh. Demo cách lần sinh hơn 7 ngày thì chạy lại `python3 demo/files/make-demo-files.py` (`reset.sh` tự chạy).

> Nói khi mở: **ADMIN không làm thay OPERATOR/ARBITRATOR** (không fallback role). Thử mở `/disputes` bằng admin1 → bị chặn.

Hai nhánh đã có mẫu cho API đang được đánh dấu `planned`: hồ sơ pháp lý thửa 112 nằm trong `2-lo-dat/ho-so-phap-ly/`; ba đơn thu hồi, phủ nhận hoặc tạm đình chỉ nằm trong `1-dang-ky-tai-khoan/seller-moi/`, dùng kèm CCCD giám đốc. Mỗi đơn là một kịch bản độc lập.

## Cảnh 1 — BF-02 Lô đất + niêm yết (SELLER, OPERATOR) ~4'

1. **seller1** `/seller/plots`: tạo lô bằng ghim tay hoặc KML.
   - Vẽ ở **108.04 E, 12.67 N** (Buôn Ma Thuột) → sau ≤60 s thành `LOW_RISK`.
   - Vẽ ở **108.10–108.14 E, 12.72–12.76 N** → `HIGH_RISK` → mở review `FOREST_RISK`.
2. **operator1** `/operations/plot-reviews`: review lô **Hộ Y Thắng Mlô** đã có sẵn trích lục + ảnh thực địa → mở, xem file, kết luận.
3. **seller1** `/seller/listings`: tạo listing từ lô LOW_RISK, ngành **Cà phê**. File KML: `demo/files/2-lo-dat/`.

Nói: dữ liệu rừng là baseline demo `demo-daklak-v1`, bản thật nạp từ Earth Engine (#726).

## Cảnh 2 — BF-03 Đề nghị → thương lượng → ký → kích hoạt (BUYER ↔ SELLER) ~6'

1. **buyer1** `/listing` → chọn listing → **Tạo đề nghị** (`/contracts/new`): khối lượng, giá, lịch đợt giao, cọc.
   Trạng thái `OFFERED`.
2. **seller1** `/contracts` → mở hợp đồng → sửa điều khoản (counter) → `NEGOTIATING`.
3. **buyer1** chấp nhận / sửa lại. Chỉ ra: mỗi lần sửa là 1 terms hash mới.
4. Ký: **buyer1** bấm ký → MailHog lấy OTP → nhập. **seller1** làm tương tự trên **cùng terms hash**.
   → `SIGNED`. Nói: **ký ≠ kích hoạt**.
5. Chờ vài giây → escrow khoá cọc (`escrow.deposit_locked`) → `ACTIVE`. Cả 2 cửa sổ tự cập nhật trạng thái.
6. **buyer1** `/escrow`: thấy khoản cọc đang khoá.

Nhánh phụ (nếu hỏi rút đề nghị): trước chữ ký thứ 2, bên đề nghị **Rút** → `WITHDRAWN`, không có remedy leg.

## Cảnh 3 — BF-04 Giao hàng sạch (BUYER ↔ SELLER) ~4'

Trên hợp đồng #2, đợt 2 (đã khoá tiền). File: `demo/files/3-giao-hang-sach/`.
1. **seller1** khai cân (khối lượng + ảnh phiếu cân) → `SELLER_WEIGHED`.
2. **buyer1** khai nhận (khối lượng nhận + ảnh) → `BUYER_RECEIVED`.
3. **buyer1** xác nhận → `SETTLED`; tiền đợt chuyển cho seller, settlement path `CLEAN_CONFIRMED`.

## Cảnh 4 — Tranh chấp → giám định → phán xử (BUYER, SELLER, INSPECTOR, ARBITRATOR) ~7'

Live: hợp đồng #2 đợt 2 (phiếu cân và biên bản giám định trong `demo/files/4-tranh-chap/ea-tu/`). Nếu đã tất toán đợt 2 ở cảnh 3, mở hợp đồng #6 đã có biên bản và bắt đầu ở bước 4.
1. **seller1** khai cân, **buyer1** khai nhận 920 kg và gắn cờ `QUANTITY`. Nếu chọn nhánh `QUALITY`, hai bên dùng cặp phiếu 1.000 kg của cảnh 3, khai nhận đủ và gắn cờ chất lượng. Khi giám định nhánh này, dùng `ea-tu/inspector-giam-dinh-do-am.pdf`: đo được và chấp nhận 1.000 kg, độ ẩm 13,7 %, tạp chất 0,5 %, hạt đen vỡ 3,0 %.
2. **seller1** phản đối → `CONTESTED` → hệ thống yêu cầu giám định Level 1.5.
3. **inspector1** `/inspections`: danh sách **Phân công của bạn** (mới, #749) → **Chọn** → tải biên bản (PDF/JPG) → nhập kết quả (khối lượng chấp nhận, độ ẩm, tạp chất, đen vỡ) → ký nộp (yêu cầu đăng nhập lại gần đây).
4. **arbitrator1** `/disputes` → mở case → thấy `computedResolution` tính sẵn từ biên bản → **chỉ duyệt**, không sửa số.
5. Quyết định có lỗi → **contest window 2 ngày làm việc** (GB-50). Bên bị kết lỗi thấy nút phản đối trên `BreachCasePanel`.
6. Hết hạn / không phản đối → `remedy.finalized` → tiền chế tài + khoá uy tín.

Câu chốt: **cáo buộc không bao giờ gây hậu quả tiền/uy tín**; chỉ `AttributionDecision` → `remedy.finalized` mới gây.

## Cảnh 5 — BF-05 (chọn 1–2 tuỳ thời gian) ~5'

**a. Buyer hết tiền khi tới hạn nộp tiền đợt (#239)**
```bash
bash backend/scripts/demo/set-insufficient-funds.sh 1de004cd-8493-463c-8f32-6c7b75bcbf16 on   # buyer1
```
→ khi job khoá tiền đợt chạy: `FUNDING_FAILED`, cửa sổ khắc phục bắt đầu, buyer nhận mail.
**operator1** `/operations/milestone-funding` → mở đợt → **Thử khoá lại** (còn bật switch → lỗi lại, giữ nguyên số ngày còn lại).
Tắt switch (`... off`) → thử lại → `LOCKED`.

**b. Seller không giao (#240)** — **buyer1** trên đợt quá hạn: **"Seller không giao hàng"** (`NON_DELIVERY`) → **arbitrator1** xử → contest bởi arbitrator khác.

**c. Bất khả kháng (#244)** — **seller1** **"Báo bất khả kháng"** (1–10 bằng chứng) → **arbitrator1** `/disputes/force-majeure` duyệt → mức cam kết mới.

**d. Chấm dứt thoả thuận (#242)** — **buyer1** đề nghị chấm dứt → **seller1** đồng ý → hoàn tiền → `TERMINATED`.

**e. Thay thế hợp đồng (#243, D128)** — **buyer1** **"Đề xuất thay thế hợp đồng"** → **seller1** **"Đồng ý thay thế"** → 2 bên ký OTP bản mới → hợp đồng cũ `SUPERSEDE_REFUND_PENDING` → `SUPERSEDED`, bản mới `ACTIVE`.

## Cảnh 6 — Quản trị & uy tín (OPERATOR, ARBITRATOR, ADMIN) ~3'

1. **operator1** `/operations/reputation`: đề xuất mở khoá sớm (`UNLOCK_EARLY`) → **arbitrator1** `/disputes/reputation-actions` duyệt/ từ chối (maker-checker; tự duyệt đề xuất của mình bị chặn).
2. **admin1** `/admin/level2-organisations`: allowlist tổ chức giám định Level 2.
3. **admin1** `/admin/audit`: chuỗi hash audit + kiểm tra toàn vẹn. `/admin/analytics`: biểu đồ.

---

## Nếu có sự cố trong lúc demo

| Hiện tượng | Xử lý |
|---|---|
| Trang trắng / 401 liên tục | Đăng xuất, đăng nhập lại actor đó; hoặc `bash demo/actors.sh <actor>` |
| Trạng thái không đổi sau khi ký | Chờ 5–10 s (outbox poller), F5 |
| Không thấy OTP | MailHog http://localhost:8025, tìm theo email `<actor>@test.com` |
| Lô đất mãi `PENDING` | Lô vẽ ngoài vùng 107.90–108.30 E, 12.50–12.85 N, hoặc vẽ trước khi nạp baseline |
| Service chết | `cd backend && docker compose -f docker-compose.yml -f compose.demo.yml up -d <service>` |
| Dữ liệu rối sau khi tập | `bash demo/reset.sh -y` |
| Contest chọn **Level 2** báo lỗi 400 | BE contract-service chưa làm D114 tier — chỉ demo contest Level 1.5 |
