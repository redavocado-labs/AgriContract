---
name: contract-document-consent-phase2-design
description: "Chuẩn hoá hợp đồng cà phê Việt Nam, bằng chứng đồng ý theo từng hành vi và vòng đời tài liệu hợp đồng Phase 2."
status: DESIGNED — chưa code.
metadata:
  type: design
  phase: 2
  related: "signature-phase2-design.md; milestone-escrow-phase2-design.md; file-service-phase2-design.md; hash-chain-phase2-design.md; notification-service-phase2-design.md"
---

## 1. Phạm vi đã chốt

Phase 2 chỉ hỗ trợ giao dịch nội địa Việt Nam và chỉ hỗ trợ hàng hoá `COFFEE`. Mọi API/schema tạo mới phải reject commodity khác; dữ liệu legacy đã ký chỉ được đọc/vận hành theo snapshot cũ, không được dùng để tạo hợp đồng Phase 2 mới.

AgriContract dùng một mẫu hợp đồng mua bán cà phê B2B tiếng Việt có version và một phụ lục chất lượng cà phê có version. Không tuyên bố mẫu này “đạt ISO 27001” hoặc “đạt ANSI”: ISO/IEC 27001 là chuẩn hệ thống quản lý an toàn thông tin, không phải chuẩn nội dung hợp đồng; ANSI không phải một mẫu hợp đồng quốc tế duy nhất. Phụ lục chất lượng dẫn **phương pháp** lấy mẫu và đo theo TCVN (D144, xem §5c), không tuyên bố hàng đạt một tiêu chuẩn hạng nào; ngưỡng chất lượng do hai bên thoả thuận.

## 2. Giá trị pháp lý và ranh giới tuyên bố

Cơ chế ký vẫn là chữ ký điện tử tầng cơ sở theo `signature-phase2-design.md`: định danh tài khoản, thẩm quyền đại diện, step-up authentication, OTP, hash nội dung bất biến, timestamp và audit trail. Checkbox là bằng chứng thể hiện ý chí đối với đúng hành vi và đúng nội dung đang hiển thị; nó không phải vân tay sinh trắc học, không phải “điểm chỉ” vật lý và không tự nâng chữ ký thành chữ ký số có chứng thư CA.

Hệ thống phải chứng minh được đồng thời:

1. ai thực hiện hành vi;
2. người đó có quyền đại diện tại thời điểm thực hiện;
3. họ đã được hiển thị đúng statement và đúng nội dung;
4. họ chủ động tick checkbox và hoàn tất mức xác thực tương ứng;
5. nội dung, thời điểm và chuỗi audit không bị sửa sau đó.

## 3. Hồ sơ mẫu hợp đồng

```text
ContractTemplateProfile:
  contractTemplateCode = VN_COFFEE_B2B
  contractTemplateVersion
  contractTemplateHash
  coffeeQualityProfileVersion
```

`contractTemplateCode`, `contractTemplateVersion`, `contractTemplateHash` và `coffeeQualityProfileVersion` là một phần của `ContractTermsSnapshot`, được canonicalize theo RFC 8785 trước khi tính `signedContentHash`. Thay bất kỳ version/hash nào phải làm đổi `signedContentHash` và bắt hai bên xem/ký lại.

Mẫu dùng mô hình hybrid:

- Điều khoản pháp lý cố định nằm trong template có version: chủ thể, giải thích thuật ngữ, luật áp dụng, hiệu lực, thông báo, bất khả kháng, vi phạm, chấm dứt và giải quyết tranh chấp.
- Điều khoản thực thi nằm trong field có cấu trúc: giá, khối lượng, milestone, giao nhận, chất lượng, inspection, đặt cọc, penalty và remedy.
- Điều khoản hybrid có cả câu chữ render cho người đọc và rule cấu trúc cho hệ thống. Text và rule phải cùng lấy từ một snapshot/version; không được để PDF nói một ý còn engine tính một ý khác.

Mẫu hiện hành là **2.0** (D143): câu chữ đầy đủ, có biến thể theo snapshot — xem §5c.

**Giải quyết tranh chấp ngoài nền tảng (chốt 07/11/2026):** template không chọn toà án hay trọng tài thay các bên. Điều khoản cố định ghi: tranh chấp không giải quyết được trong quy trình của nền tảng (giám định, `ARBITRATOR` nội bộ, contest window) do các bên tự giải quyết theo pháp luật Việt Nam; nền tảng cung cấp hồ sơ chứng cứ (terms snapshot, `signedContentHash`, consent, signature, audit chain, PDF) khi được yêu cầu. Nền tảng không phải một bên của tranh chấp đó. Không có thoả thuận trọng tài thì thẩm quyền mặc định thuộc toà án; các bên vẫn có thể tự lập thoả thuận trọng tài sau khi tranh chấp phát sinh. `ARBITRATOR` của nền tảng là người phân xử nội bộ, không phải trọng tài thương mại theo luật. Vì template đã có điều khoản rõ ràng, không còn bước chặn ký do thiếu cấu hình cơ quan giải quyết tranh chấp.

## 4. Bằng chứng đồng ý theo từng hành vi

```text
ConsentEvidence:
  consentId
  actionType
  subjectType
  subjectId
  actorUserId
  actorRole
  statementCode
  statementVersion
  statementHash
  presentedContentHash
  consentedAt
  correlationId
```

`statementHash` là SHA-256 của đúng câu checkbox đã hiển thị. `presentedContentHash` gắn consent với nội dung mà người dùng đang nhìn; server không tin hash do client tự quyết mà phải đối chiếu với hash hiện hành của subject. Consent record append-only, được ghi cùng transaction của hành vi hoặc transaction chuẩn bị challenge tương ứng.

| Nhóm hành vi | Ví dụ | Mức bằng chứng |
|---|---|---|
| Ký/cam kết rủi ro cao | ký hợp đồng, xác nhận mutual replacement, **xác nhận** mutual termination (`CONFIRM_MUTUAL_TERMINATION`) và chấm dứt do vi phạm (`TERMINATE_FOR_BREACH`) (D137, 02/12/2026 — trước đó chỉ có checkbox FE, không bản ghi), yêu cầu huỷ hợp đồng khoá cọc thất bại (`CANCEL_ACTIVATION`, D42), nhận phần bên kia trong tranh chấp milestone (`CONCEDE_DISPUTE`) và đề xuất/xác nhận thoả thuận con số (`SETTLE_DISPUTE`) (D57, milestone-escrow §3.4) | Checkbox bắt buộc + session step-up còn hạn + OTP bind subject/action/content hash |
| Xác nhận vận hành có hệ quả | **đề nghị** mutual termination (`PROPOSE_MUTUAL_TERMINATION`, D137 — bên kia còn phải xác nhận), khai cân giao (`DECLARE_SELLER_WEIGHT`, D74, milestone-escrow §3.2.1; mỗi lần sửa trong 1 tiếng là một consent mới), ghi nhận cân nhận hàng (`RECORD_BUYER_RECEIPT`), xác nhận nhận hàng sạch (`CONFIRM_CLEAN_RECEIPT`), báo lỗi hàng (`FLAG_MILESTONE_ISSUE`), seller phản đối báo lỗi (`CONTEST_MILESTONE_FLAG`) (D76/D80, milestone-escrow §3.2.2), seller khai bất khả kháng (`CLAIM_FORCE_MAJEURE`) và ARBITRATOR duyệt/bác (`RESOLVE_FORCE_MAJEURE`) (D127, milestone-escrow §5), chấp nhận giá trong band | Checkbox bắt buộc + authenticated session + ownership/role check |
| Dừng thương lượng không hệ quả | rút offer trước chữ ký thứ hai (`WITHDRAW_OFFER`, D43) | Authenticated session + là buyer/seller của hợp đồng; không checkbox, không OTP — không đụng tiền, không tạo nghĩa vụ. UI hộp xác nhận chống bấm nhầm |
| Quyết định quản trị | resolve breach/force majeure | Statement xác nhận quyết định + authenticated privileged session + maker-checker nếu owner design yêu cầu |

Statement phải đặc thù theo hành vi, không dùng một câu “Tôi đồng ý” chung. Ví dụ xác nhận nhận hàng phải nói rõ số lượng/evidence đang xác nhận và ghi rõ việc nhận hàng không mặc nhiên từ bỏ quyền kiểm tra chất lượng, khiếu nại hoặc inspection còn hiệu lực theo hợp đồng.

Client gửi `statementVersion` và `presentedContentHash`; server resolve `statementCode`, tính lại `statementHash`, kiểm tra version đang active và kiểm tra `presentedContentHash` đúng subject hiện hành. Sai action, subject, version hoặc hash đều reject và không tạo side effect.

**Rà soát 02/12/2026:** kết quả đối chiếu từng câu chữ với hành vi backend, các checkbox chỉ có ở FE (chấm dứt theo thoả thuận, chấm dứt do vi phạm — chưa có bản ghi dù bảng trên xếp tầng cao) và các bản câu chữ mới: `consent-audit-phase2.md`.

**Bổ sung 02/12/2026 (D136):** bảng trên là consent **gắn hành động** (xác nhận một lần, không rút). Consent **bật/tắt được** — điều khoản sử dụng, nhận giới thiệu RFQ, cho gửi thay listing, chia sẻ giấy tờ gốc, tra MST — nằm ở sổ consent của user-service (`user-service-phase2-design.md` §12), có lịch sử đồng ý/rút, các service kiểm qua API nội bộ trước khi làm và mỗi thay đổi vào chuỗi hash qua `consent.changed`.

## 5. Vòng đời tài liệu

```text
ContractDocument:
  documentId
  contractId
  documentType
  templateCode
  templateVersion
  sourceContentHash
  documentFileHash
  fileId
  status = PENDING | READY | FAILED
  generatedAt
  failureReason
```

`sourceContentHash` là hash nội dung pháp lý canonical, ví dụ `signedContentHash`. `documentFileHash` là SHA-256 của bytes PDF đã render. Hai hash giải quyết hai câu hỏi khác nhau và tuyệt đối không dùng thay nhau.

Các loại tài liệu Phase 2:

- `DRAFT_PREVIEW`: sinh từ offer/negotiation hiện hành, luôn có watermark `CHƯA CÓ HIỆU LỰC`; có thể sinh lại vì chưa phải bản ký cuối.
- `PARTIALLY_SIGNED`: bản trình bày sau chữ ký đầu, thể hiện rõ còn chờ bên kia và chưa phải bản final.
- `FINAL_SIGNED_CONTRACT`: PDF bất biến sau chữ ký thứ hai, lưu qua file-service với `ingestChannel = SYSTEM_GENERATED`.
- `ACTIVATION_CONFIRMATION`, `DELIVERY_RECEIPT`, `INSPECTION_RECORD`: tài liệu hậu ký độc lập, tham chiếu contract/hash gốc; không sửa bytes hoặc nội dung của `FINAL_SIGNED_CONTRACT`.

`FINAL_SIGNED_CONTRACT` dùng `templateCode = VN_COFFEE_B2B`; tài liệu hậu ký dùng code riêng có prefix `VN_COFFEE_...` và version riêng, nhưng luôn reference `sourceContentHash` của contract/action nguồn.

Flow final document:

```text
Chữ ký thứ hai commit
  -> Contract SIGNED + publish contract.signed
  -> tạo ContractDocument PENDING
  -> durable worker render PDF
  -> file-service lưu blob SYSTEM_GENERATED
  -> ContractDocument READY
  -> publish contract.document_generated
  -> notification-service gửi final PDF/email anchor
```

Không render PDF trong transaction ký. Lỗi render/file storage không được làm mất hoặc rollback hai chữ ký; worker retry idempotent theo `documentId`, và cùng một final source/version chỉ có một document READY. Final PDF không được overwrite; sửa lỗi nội dung phải tạo contract replacement/version mới theo flow nghiệp vụ, không thay file cũ.

### 5b. Ký số PDF của sàn (mới 03/12/2026, D141)

Mọi PDF contract-service trả ra hoặc lưu (`DRAFT_PREVIEW`, `PARTIALLY_SIGNED`, `FINAL_SIGNED_CONTRACT`, tài liệu hậu ký, bảng kê 02/TNDN) được **ký PDF/CMS** ngay sau khi render, trước khi lưu qua file-service hay trả bytes. Chung luật với sao kê (escrow) và gói bằng chứng EUDR (audit-service):

- **Một thư viện** trong `shared/java` (PDFBox): nạp khoá riêng + chứng thư (PKCS#12 + mật khẩu) từ biến môi trường như mọi secret khác — không commit, không nằm trong image; thiếu khoá → service không khởi động. **Một khoá** cho cả sàn, người nhận chỉ đối chiếu một dấu vân tay "AgriContract".
- Ký ≠ chữ ký của các bên. Chữ ký PDF chỉ chứng minh **file không bị sửa kể từ lúc sàn xuất ra**; ý chí của buyer/seller vẫn là chữ ký trong hệ thống (§4, signature design). Không dùng CA giả lập (D140).
- `documentFileHash` là SHA-256 của bytes **đã ký** (bytes được lưu và gửi đi).
- Người nhận mở bằng Adobe/Foxit: sửa một con số → trình đọc báo chữ ký không hợp lệ. Chứng thư tự ký → đối chiếu dấu vân tay ở 3 chỗ ngoài file: trang công khai, chân mail hợp đồng, record trong chain (hash-chain §4.7). Không in dấu vân tay vào chính PDF.

### 5c. Nội dung PDF hợp đồng (mới 03/12/2026, D143, #887)

PDF chỉ in thứ có nguồn: snapshot đã ký, dòng `Signature` + `ConsentEvidence`, và mẫu có version. Không đọc dữ liệu sống của user-service lúc render.

**Mẫu `VN_COFFEE_B2B` 2.0** thay 1.0 (bản tạm 9 dòng; chưa có hợp đồng thật nào ký với 1.0, dữ liệu demo seed lại). File `contract-template/VN_COFFEE_B2B-2.0.xhtml` trong contract-service:

- `${key}` là ô điền từ snapshot. `<?if key=VALUE?>…<?endif?>` là **biến thể câu**: file chứa mọi biến thể, code giữ đúng biến thể theo giá trị trong snapshot và bỏ phần còn lại. `contractTemplateHash` tính trên cả file nên mọi biến thể đều nằm trong chữ ký.
- Biến thể theo: `deliveryResponsibility`, `riskTransferPoint`, `titleTransferPoint`, có cọc seller hay không (`sellerDepositRate > 0`), `inspectionRequirement`, có `level2InspectorOrg` hay không, `legalProfile.damagesPolicy`. Thêm giá trị enum mới = thêm biến thể = lên version mẫu.
- Câu chữ từng điều phải khớp design, không viết theo trí nhớ: Điều 3 (D77 hao hụt, `shortfallPenaltyThreshold`, không phải giao khi tiền đợt chưa khoá), Điều 4 (đặt cọc Điều 328, huỷ kích hoạt §3.1, khắc phục khoá tiền §6b, `disputeFloorReleaseRate`), Điều 5 (`buyerConfirmWindowDays`, 4 nhánh trả lời báo lỗi D82, rút báo lỗi D92, `LOSER_PAYS`), Điều 6 (D120), Điều 7 (cáo buộc không hậu quả, contest GB-50, Level 2 theo D114, phạt trên phần nghĩa vụ bị vi phạm, cọc mất trừ vào phạt, `damagesPolicy`), Điều 8 (§6.1, D87), Điều 9 (ngày làm việc, hạn 23:59:59.999 ICT). Sửa một luật nghiệp vụ mà câu tương ứng trong mẫu đổi nghĩa → lên version mẫu trong cùng PR.
- Không có điều thuế/hoá đơn (design không có). Không có chức danh người ký (không có nguồn).

**Thông tin hai bên** (`ContractTermsSnapshot.parties`, planned): tên pháp lý, MST, địa chỉ trụ sở của tổ chức buyer và seller, lấy qua `getOrganizationPartyDetailsInternal` (user-service §10) mỗi lần tạo hoặc sửa điều khoản, nằm trong `signedContentHash`. Tổ chức đổi địa chỉ sau khi ký không làm đổi hợp đồng đã ký. **Không có số tài khoản ngân hàng** (D142): Điều 4 ghi tài khoản phong toả/nhận tiền là tài khoản đã đăng ký và xác minh trên sàn **tại thời điểm** phong toả hoặc chuyển tiền; đổi tài khoản không phải sửa hợp đồng.

**Thời hạn in trong hợp đồng phải nằm trong snapshot.** Ba thời hạn trước là config nay là field snapshot (planned), server điền từ config lúc tạo/sửa điều khoản, hai bên không đàm phán; config chỉ là mặc định cho hợp đồng mới: `sellerResponseWindowDays` (cũng là contest window 2 ngày GB-50), `fundingCureWindowDays`, `activationCancelOneSidedWindowBusinessDays`. Hợp đồng chạy theo số trong snapshot suốt đời, không theo config hiện tại. Quy chế/điều khoản sử dụng (D136) điều chỉnh quan hệ người dùng–sàn, không chứa điều khoản của hợp đồng mua bán.

**Số hợp đồng** `contractNumber` = `AC-<năm>-<6 chữ số>`, cấp lúc tạo offer (sequence theo năm), không đổi, không thay `contractId`. Không nằm trong `signedContentHash` (là định danh, không phải điều khoản) nhưng in trên mọi trang.

**Bố cục:**

1. Đầu trang: tên sàn + số hợp đồng; quốc hiệu, tiêu ngữ; tên hợp đồng; mẫu + version, version phụ lục chất lượng.
2. Căn cứ: BLDS 2015, LTM 2005, Luật GDĐT 2023, Điều khoản sử dụng nền tảng AgriContract mà hai bên đã chấp thuận (`terms-of-use.md`, gồm cả quy chế hoạt động).
3. Hai bên từ `parties`; dòng "Người đại diện ký" từ căn cứ đại diện lưu cùng chữ ký (signature §3, D132) — trống ở bản chưa ký.
4. Điều 1–11 (mẫu 2.0), rồi khối chữ ký, dòng toàn vẹn (`signedContentHash` + câu hướng dẫn mở bằng Adobe/Foxit, không in dấu vân tay §5b).
5. Phụ lục 1 lịch giao và tiền từng đợt, Phụ lục 2 chất lượng (ngưỡng thoả thuận + phương pháp D144: lấy mẫu TCVN 5702:1993; độ ẩm TCVN 6928:2007 (ISO 6673); tạp chất lạ và khuyết tật TCVN 4808:2007 (ISO 4149) với bảng tham chiếu TCVN 7032:2007 (ISO 10470); cỡ hạt TCVN 4807:2013 (ISO 4150); không ghi "đạt TCVN 4193"), Phụ lục 3 nguồn gốc (lô, mức xác minh, hash hình học rút gọn, gói bằng chứng).
6. Trang **Chứng nhận ký điện tử** (chỉ ở `PARTIALLY_SIGNED`/`FINAL_SIGNED_CONTRACT`).

Chân trang mọi trang: số hợp đồng + mẫu/version, `signedContentHash` rút gọn, "Trang x/y".

**Khối chữ ký** (theo kiểu đã kiểm chứng của DocuSign, không dán ảnh chữ ký tay hay con dấu): khung "Đã ký điện tử trên AgriContract", tên người ký, mã chữ ký rút gọn từ `signatureId`; dưới khung "Ký ngày dd/MM/yyyy", họ tên và căn cứ ("Người đại diện theo pháp luật" / "Theo giấy ủy quyền số …, hiệu lực đến …"). Bên chưa ký: ô trống "(Ký điện tử trên sàn AgriContract)".

**Trang chứng nhận ký**, mỗi dòng có nguồn:

| Dòng | Nguồn |
|---|---|
| Hợp đồng, mã nội dung, thời điểm hoàn tất | `contractNumber`, template, `signedContentHash`, `signedAt` của chữ ký thứ hai |
| Mã chữ ký (khớp mã dưới khung ký) | `Signature.signatureId` |
| Người ký, tổ chức + MST, căn cứ đại diện | `signerDisplayName`, `parties`, basis lưu cùng chữ ký |
| Tài khoản | email người ký, che bớt |
| Câu đồng ý + version + thời điểm | `ConsentEvidence.statementCode/statementVersion/consentedAt` |
| Đăng nhập lại, OTP, ký | `authTime`, OTP verify, `signedAt` |

Không in IP (`ipAddress` còn NULL tới khi gateway chuyển IP đã kiểm, signature §6). Giờ GMT+7 lấy từ máy chủ. Câu cuối trang: bằng chứng gốc do sàn lưu và cung cấp khi được yêu cầu; chữ ký số PDF của sàn chỉ chứng minh file không bị sửa, không thay chữ ký hai bên.

**Mẫu trống** (xem trước, đào tạo): ô điền là dòng chấm, mọi biến thể câu in kèm nhãn "[Nếu …:]", trang chứng nhận chỉ có một câu giải thích.

## 6. API và event

Public read surface do contract-service sở hữu:

```text
GET /api/v1/contracts/{contractId}/document-preview
GET /api/v1/contracts/{contractId}/documents
GET /api/v1/contracts/{contractId}/documents/{documentId}
```

Endpoint list trả metadata; endpoint theo `documentId` proxy bytes của document READY sau khi kiểm tra participant ownership. Không lộ bucket/object key trực tiếp. Preview chỉ render server-side từ snapshot hiện hành và bắt buộc watermark.

Canonical event `contract.document_generated` mang `documentId`, `contractId`, `documentType`, `fileId`, `sourceContentHash`, `documentFileHash`, `templateCode`, `templateVersion`, `generatedAt`, và `signingCertificateFingerprint` (D141, hash-chain §4.7). Audit-service ingest event này; notification command cho final document dedup theo `documentId + recipient + notificationType`.

## 7. Lưu trữ, retention và kiểm chứng

- file-service đánh dấu final PDF là `SYSTEM_GENERATED`, áp retention/legal hold ít nhất bằng evidence hợp đồng và chỉ cho tải qua authorization proxy.
- audit-service lưu cả `sourceContentHash` và `documentFileHash` trong typed content của record; verify lại hash bytes file tách biệt với verify chain.
- Email final document chỉ được gửi sau `contract.document_generated`, không gửi file “final” trực tiếp từ `contract.signed` khi PDF chưa READY.
- Dữ liệu consent, signature, template profile, document metadata và audit record đều append-only về mặt nghiệp vụ.

## 8. Known limitations

- Chưa tích hợp chữ ký số CA hoặc ký sinh trắc học; không được marketing checkbox là điểm chỉ/vân tay thật.
- Phương pháp đo theo TCVN (D144) nhưng ngưỡng là thoả thuận, không đối chiếu bảng hạng của TCVN 4193:2014 (bản đầy đủ chưa đọc được); `coffeeQualityProfileVersion` vẫn là profile nội bộ có version.
- Template không chọn sẵn toà án hay trọng tài thương mại: tranh chấp ngoài nền tảng do các bên tự giải quyết theo pháp luật Việt Nam (§3). Câu chữ điều khoản cần luật sư duyệt trước production.
- PDF chuyên nghiệp là representation của snapshot đã ký, không phải nguồn sự thật thay cho structured terms/hash.

---

*Design chốt: 06/10/2026 · Phạm vi Việt Nam + cà phê · Chưa code · Không đồng bộ Architecture/SDS/DOCX trong đợt này.*
