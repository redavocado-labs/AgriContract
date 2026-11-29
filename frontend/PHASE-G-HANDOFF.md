# Phase G — BF-05 (Chấm dứt hợp đồng, Nộp tiền đợt thất bại, Bất khả kháng, Tự quy lỗi)

Frontend dùng API Gateway qua Axios. Chế độ `VITE_MOCK_API=bf04` chỉ hoạt động trong DEV (đã cô lập ở `src/mocks/` và không lọt vào production bundle).

## Thao tác và API

Trong bảng, `C = /api/v1/contracts/{contractId}`, `M = C/milestones/{milestoneId}`.

| Màn / Thao tác | Endpoint | Backend thật và mock |
|---|---|---|
| Buyer/Seller — đề nghị chấm dứt theo thoả thuận (`#242`, D105) | `POST C/termination/mutual/propose` | **BE THẬT** (đã merge #791). Mock DEV kiểm tra hạn 3 ngày làm việc, giới hạn 3 lượt/bên, chặn khi có đợt giao dở (`SELLER_WEIGHED`..`FORCE_MAJEURE_PENDING_REVIEW`) hoặc `FUNDING_PENDING`. |
| Buyer/Seller — xác nhận đề nghị chấm dứt theo thoả thuận (`#242`, D105) | `POST C/termination/mutual/confirm` | **BE THẬT** (đã merge #791). Hiện dialog hậu quả tiền (cọc về chủ, đợt khoá chưa cân hoàn buyer, không phạt), chỉ bên nhận đề nghị mới bấm được. |
| Bên bị hại — chấm dứt do vi phạm (`#242`, D105) | `POST C/termination/execute` | **BE THẬT** (đã merge #791). Chỉ hiện cho `holderRole` trong `terminationRights` khi `!blocked`, kèm checkbox hậu quả tiền; bên vi phạm và `ARBITRATOR` không thấy nút. |
| Theo dõi trạng thái chấm dứt & chờ hoàn tiền (`#242`, D93/D105) | `GET C` | **BE THẬT** (`mutualTerminationProposal`, `mutualTerminationProposalsUsed`, `terminationRights`, `terminalDecision`). Khi `terminalDecision` có mặt và `moneyCleared = false`, khoá thao tác giao nhận trên chi tiết hợp đồng và chi tiết đợt. |
| Buyer/Seller/OPERATOR — xem đợt nộp tiền thất bại & hạn khắc phục (`#239`, D117) | `GET M`, `GET C` (`MilestoneResponse.fundingFailureReason`, `fundingCure`) | **Mock theo contract #239 mới.** Hiện lý do (`INSUFFICIENT_BALANCE` / lỗi bank), trạng thái `RUNNING`/`PAUSED`/`BREACH_DECIDED`, đếm ngược `deadline` (giữ nguyên kể cả khi `FUNDING_PENDING` đang thử lại) và hậu quả quá hạn. |
| OPERATOR — danh sách đợt nộp tiền thất bại (`/operations/milestone-funding`, lazy) (`#239`) | `GET /api/v1/contracts/milestone-funding-failures?page=&size=` | **Mock DEV theo contract #239.** Hàng đợi `OPERATOR` (`items`, `page`, `size`, `totalElements`), hiện `buyerOrgName`, `sellerOrgName`, `batchAmount`, `fundingFailureReason`, `fundingCure`, bấm vào chi tiết đợt để xử lý. |
| OPERATOR — thử khoá lại tiền đợt trong trang chi tiết đợt (`#239`, D117) | `POST M/funding/retry` | **BE #239 đã có (chạy thật được); FE test bằng mock.** Trả `204` hoặc `409 MILESTONE_FUNDING_NOT_RETRYABLE`, giữ nguyên `fundingCure` nếu bên mua vẫn thiếu tiền. |
| Seller — khai bất khả kháng cho từng đợt (`#244`, D127 / PR `#819`) | `POST M/evidence`, `POST M/force-majeure` | **Mock theo PR `#819`.** Cho phép khai trên `CREATED`/`IN_PROGRESS`/`SELLER_WEIGHED` và đợt đang mở `#240` (`NON_DELIVERY`/`FAILURE_TO_RECEIVE`), upload `1–10` `evidenceFileIds`, tự tính hạn draft trước khi gửi để hiện ô `lateReason` (luôn gửi `lateReason` hoặc `null`), ẩn nút khi `forceMajeureClaimsLeft === 0` (`409 FORCE_MAJEURE_CLAIM_LIMIT`), consent `CLAIM_FORCE_MAJEURE_AS_SELLER` 1.0. |
| ARBITRATOR — hàng đợi bất khả kháng (`/disputes/force-majeure`, lazy) (`#244`, D127) | `GET /api/v1/arbitration/force-majeure` | **Mock theo PR `#819`.** Trả `ForceMajeureClaimPage` gồm `ForceMajeureClaimView`, badge `Báo trễ` khi `late = true` + `Tranh chấp` khi `contestStatus === "CONTESTED"`; ẩn nút mở xét nếu `resolvedBy === viewer` (`SAME_ARBITRATOR`). |
| ARBITRATOR — xét duyệt & phản đối bất khả kháng (`#244`, D127) | `POST M/force-majeure/resolve`, `POST C/breach-cases/{claimId}/contest` | **Mock theo PR `#819`.** Kết luận `0` / `X` / `REJECTED` (banner giữ nguyên `#240` khi có `heldBreachCaseId`), consent `RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR` 1.0, mở phản đối `contestStatus = OPEN` (không qua Level 1.5/2, dùng `getBreachCase(contractId, forceMajeureClaimId)` lấy `resolvedBy`). |
| Buyer/Seller — đề xuất & xác nhận thay thế hợp đồng (`#243`, D128 / PR `#823`) | `POST C/replacement/propose`, `POST C/replacement/confirm`, `GET C` | **Mock theo PR `#823`.** Trên `ACTIVE` detail, nút `"Đề xuất thay thế hợp đồng"` mở `<OfferTermsFields>` dùng chung với `CreateContractPage` (điền sẵn điều khoản cũ, giữ nguyên `listingId`), ẩn khi `replacementProposalsUsed[role] === 3` hoặc đang mở `replacementProposal`/`mutualTerminationProposal`. Bên còn lại bấm `"Đồng ý thay thế"` (không sửa trực tiếp trên bản nháp); mở ký OTP khi `confirmedAt != null`. Hiển thị badge & banner `"Đang thay thế"` / `"Đang hoàn tiền để thay thế"` / `"Đã được thay thế"` (readonly, link `supersededByContractId`) và `"Thay thế hợp đồng #…"` / `"Chờ hoàn tiền hợp đồng cũ"` (`SIGNED`); giữ nguyên message 409 từ server (`"đợt X đang giao"`). |
| Buyer — báo "Seller không giao hàng" quá hạn (`#240`) | `POST C/breach-cases` | **Mock theo spec #240.** Hiện khi đợt `IN_PROGRESS` và đã qua `effectiveDeliveryDeadline` (23:59:59.999 giờ VN); dialog xác nhận đúng chữ spec; trả `RESOLVED` + `decisionSource: "SYSTEM"`, `contestStatus: "OPEN"` (409 nếu đang có bất khả kháng chờ xét; giữ nguyên message 409 chứa ngày khi gọi trước hạn). |
| Seller — báo "Buyer không nhận hàng" quá hạn (`#240`) | `POST C/breach-cases` | **Mock theo spec #240.** Hiện khi đợt `SELLER_WEIGHED` và đã qua `sellerDeclaration.buyerReceiveWindowClosesAt`. Nếu có chứng từ giao hàng -> `RESOLVED` (`SYSTEM`, buyer được phản đối); nếu chỉ có phiếu cân -> `REPORTED` (báo chuyển Arbitrator). Màn Buyer hiện chứng từ giao hàng seller đã nộp + nút Phản đối kèm hạn (giữ nguyên message 409 nếu báo trước hạn). |
| Buyer/Seller — form "Báo vi phạm khác" (`#240`) | `POST C/breach-cases` | **Mock theo spec #240.** Buyer chọn `LATE_DELIVERY` ("Giao trễ hạn") / `SIDE_SELLING` ("Bán hàng cam kết ra ngoài"); Seller chọn `WRONGFUL_REJECTION` ("Từ chối hàng không có căn cứ"); chọn mức `MINOR` ("Nhẹ") / `MATERIAL` ("Nghiêm trọng"), đính tệp qua `POST M/evidence`; kèm giải thích VIAC/toà án; trả `REPORTED` chờ Arbitrator. |
| Giao thiếu >5% (`SHORTFALL`) tự mở & xét xử Rổ B (`#240`) | `GET /api/v1/arbitration/breach-cases`, `POST C/breach-cases/{id}/review`, `.../resolve` | **Mock theo spec #240.** Server tự mở `requestedBy: "SYSTEM"`, `status: "REPORTED"`, `breachReasonCode: "SHORTFALL"` sau khi tất toán; hiện trên trang đợt (banner mức phạt tính trên phần thiếu) và hàng đợi `/disputes` cho `ARBITRATOR` phán quyết trực tiếp. |
| Phản đối hồ sơ `#240` (mục 1–5) & trọng tài viên lần 2 (`#240`) | `POST C/breach-cases/{id}/contest`, `.../resolve` | **Không đi giám định (ẩn hoàn toàn chọn Level 1.5/2).** Phản đối xong chuyển `UNDER_REVIEW`, `contestStatus: "CONTESTED"` về hàng đợi Arbitrator; ẩn nút phán quyết nếu user đang xem trùng `resolvedBy` lần đầu (`409 SAME_ARBITRATOR`, còn hồ sơ `SYSTEM` thì Arbitrator nào cũng nhận được). Kết luận lần 2 là cuối cùng (không còn nút Phản đối, hiện `"Muốn khiếu nại tiếp: trọng tài VIAC hoặc toà án"`). |
| Chặn cân/nhận khi hồ sơ chưa chốt & khoá trùng báo (`#240`) | `GET M`, `POST M/weigh`, `POST M/receive`, `POST M/evidence` | Đợt có hồ sơ `NON_DELIVERY` chưa xong -> ẩn form cân của Seller, hiện `"Đợt đang có hồ sơ vi phạm chờ kết luận."`; đợt có `FAILURE_TO_RECEIVE` chưa xong -> ẩn form xác nhận nhận hàng của Buyer, hiện banner tương tự (mở lại bình thường khi kết luận `"không ai lỗi"` xong). Chỉ cho báo vi phạm ở `IN_PROGRESS`/`SELLER_WEIGHED`/`BUYER_RECEIVED`/`SETTLED`, ẩn nút báo khi hồ sơ hiện tại chưa `RESOLVED` hoặc còn hạn phản đối; cho Buyer upload bằng chứng khi đang giao và cả 2 bên upload khi đợt đã xong. |
| Nhãn lý do vi phạm, kết thúc `DISPUTE_RESOLVED` & mã lỗi (`#240`) | `GET M`, `GET C`, `GET /api/v1/arbitration/breach-cases` | Bổ sung `decisionSource = "SYSTEM"` (`"Hệ thống tự kết luận (quá hạn)"`), 6 nhãn lý do, `settlement.path = DISPUTE_RESOLVED` -> `"Đã xử lý theo kết luận vi phạm"`, và các mã lỗi `BREACH_REPORT_TOO_EARLY` (giữ nguyên message ngày từ server), `SAME_ARBITRATOR`, `FORCE_MAJEURE_PENDING`. |

## Consent cho `#244` (D127 / PR `#819`)

Các chuỗi statement và công thức `presentedContentHash` cho `CLAIM_FORCE_MAJEURE_AS_SELLER` và `RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR` (version `1.0`) đã cập nhật theo D127 trong [milestone-consent.ts](file:///home/cuong/projects/AgriContract/frontend/src/features/milestones/lib/milestone-consent.ts).

## BE cần bổ sung / đang chờ merge

1. **`#239` (`contract-service`, Kai đang làm):**
   - `MilestoneResponse` bổ sung `fundingFailureReason` và `fundingCure: { status: RUNNING | PAUSED | BREACH_DECIDED, deadline }` (hiện đang mock theo shape Kai chốt; `POST .../funding/retry` đã có thật, trả `204` hoặc `409 MILESTONE_FUNDING_NOT_RETRYABLE`).
   - Endpoint hàng đợi OPERATOR: `GET /api/v1/contracts/milestone-funding-failures?page=&size=` (`items`, `page`, `size`, `totalElements`) — hiện đang mock đúng shape này.
2. **`#244` (`contract-service`, theo PR `#819`):**
   - `ForceMajeureClaimView` trong `MilestoneDetailResponse.forceMajeure` (`forceMajeureClaimId`, `claimNumber`, `eventKnownOn`, `reportDeadline`, `late`, `lateReason`, `remainingQuantityKg`, `committedQuantity`, `evidenceFileIds`, `claimedAt`, `status`, `decision`, `resolvedAt`, `contestStatus`, `contestDeadline`, `heldBreachCaseId`) + `MilestoneDetailResponse.forceMajeureClaimsLeft`.
   - `GET /api/v1/arbitration/force-majeure` trả `ForceMajeureClaimPage` (danh sách `ForceMajeureClaimView`).
   - Cho phép `uploadMilestoneEvidence` nhận file của `SELLER` khi đợt ở trạng thái `CREATED`/`IN_PROGRESS`/`SELLER_WEIGHED`.

3. **`#240` (`contract-service`, đang implement phía BE):**
   - Bổ sung field nullable `sellerDeclaration.buyerReceiveWindowClosesAt` (UTC instant) vào `MilestoneDetailResponse`.
   - Bổ sung field optional `BreachCase.resolvedBy` (ID trọng tài viên đã ra quyết định lần 1) để FE ẩn nút phán quyết lần 2 nếu trùng người cũ (BE trả `409`).
   - Cho phép `BreachCase.decisionSource` nhận giá trị `"SYSTEM"`, `POST C/breach-cases` hỗ trợ `NON_DELIVERY`, `FAILURE_TO_RECEIVE`, `LATE_DELIVERY`, `SIDE_SELLING`, `WRONGFUL_REJECTION` theo spec `#240` + `GET /api/v1/arbitration/breach-cases` trả kèm các hồ sơ `REPORTED`/`UNDER_REVIEW` của mục 1–6.

4. **`#243` (`contract-service`, theo PR `#823`):**
   - `POST C/replacement/propose` (`{ listingId, terms }` -> `201 ContractResponse`) và `POST C/replacement/confirm` (`204`).
   - `ContractResponse` bổ sung `replacesContractId`, `supersededByContractId`, `replacementProposal`, `replacementProposalsUsed`.
   - Re-validate trạng thái đợt hợp đồng cũ tại thời điểm đề xuất, xác nhận và chữ ký thứ 2 (`409` kèm `message` tiếng Việt để FE hiển thị trực tiếp).

## Kiểm thử và đo bundle

Chạy trong `frontend/` sau lần sửa cuối:

| Lệnh | Kết quả |
|---|---|
| `npm run lint` | Pass (0 lỗi; 4 cảnh báo Fast Refresh cũ trong `shared/ui`). |
| `npm run typecheck` | Pass (`tsc -b`). |
| `npm run check:architecture` | Pass (`295` modules). |
| `npm run check:contracts` | Pass (`3/3` trong `tests/frozen-contracts.test.ts`; `level2-reputation-contracts` cũng pass). |
| `npm test` | Pass (`31/31` files, `258/258` tests — gồm `bf05-remedy-labels`, `bf05-termination`, `bf05-funding-cure`, `bf05-force-majeure`, `bf05-overdue-breach`, `bf05-replacement`). |
| `npm run build` | Pass (`719` modules transformed). |
| `npm run check:bundle` | `initial`: `183,294 B` gzip (`<= 205,000 B`); `largestDeferredGzip`: `23,034 B` (`<= 30,000 B`); `deferred`: `232,919 B` gzip; **tổng**: `416,213 B` gzip (vượt ngưỡng `395,000 B` hiện tại `21,213 B` — cần nâng ngưỡng `totalLimit` trong `check-bundle.mjs` khi merge thêm màn BF-05). |
| `npm run test:e2e` | Pass (`30/30` Playwright specs — gồm 9 luồng BF-05 trong `tests/qa/bf05-flows.pw.ts`). |

## Ảnh chụp (lưu ngoài repo tại `~/Documents/capstone docs/UI/bf05/`)

- `01-termination-options-desktop.png`, `01-termination-options-mobile.png`: Chi tiết hợp đồng có mục Chấm dứt theo thoả thuận + Quyền chấm dứt do vi phạm (`#242`).
- `02-termination-breach-modal-desktop.png`: Hộp thoại xác nhận hậu quả tiền khi chấm dứt do vi phạm (`#242`).
- `03-termination-pending-money-desktop.png`, `03-termination-pending-money-mobile.png`: Hợp đồng đang chấm dứt chờ tiền về + quyết định `SYSTEM` (`#242`, `#240`).
- `04-funding-failed-detail-desktop.png`, `04-funding-failed-detail-mobile.png`: Chi tiết đợt `FUNDING_FAILED` cho OPERATOR (lý do lỗi, hạn khắc phục còn lại, hậu quả, nút thử khoá lại) (`#239`).
- `05-operator-funding-queue-desktop.png`, `05-operator-funding-queue-mobile.png`: Hàng đợi đợt nộp tiền thất bại của OPERATOR (`/operations/milestone-funding`) (`#239`).
- `06-force-majeure-claim-desktop.png`, `06-force-majeure-claim-mobile.png`: Form khai bất khả kháng cho Seller trên đợt `CREATED` (`#244`).
- `07-arbitrator-fm-queue-desktop.png`, `07-arbitrator-fm-queue-mobile.png`: Hàng đợi bất khả kháng chờ xét của ARBITRATOR (`/disputes/force-majeure`) (`#244`).
- `08-arbitrator-fm-review-desktop.png`, `08-arbitrator-fm-review-mobile.png`: Chi tiết đợt `FORCE_MAJEURE_PENDING_REVIEW` với bằng chứng và form duyệt/bác của ARBITRATOR (`#244`).
- `09-system-remedy-nondelivery-desktop.png`, `09-system-remedy-nondelivery-mobile.png`: Màn quyết định Rổ A `SYSTEM` ("Hệ thống tự kết luận (quá hạn)") với lý do `NON_DELIVERY` ("Không giao hàng") (`#240`).
- `10-overdue-non-delivery-buyer-desktop.png`, `10-overdue-non-delivery-buyer-mobile.png`: Nút "Seller không giao hàng" trên chi tiết đợt `IN_PROGRESS` đã quá `effectiveDeliveryDeadline` (`#240`).
- `11-overdue-failure-to-receive-seller-modal-desktop.png`: Modal Seller xác nhận báo "Buyer không nhận hàng" khi quá hạn nhận (`#240`).
- `11-overdue-failure-to-receive-seller-resolved-desktop.png`: Kết quả sau khi Seller báo quá hạn nhận (hệ thống tự kết luận khi đã có chứng từ giao hàng) (`#240`).
- `11-overdue-failure-to-receive-buyer-contest-desktop.png`, `11-overdue-failure-to-receive-buyer-contest-mobile.png`: Màn Buyer thấy chứng từ giao hàng của Seller + hạn phản đối + nút Phản đối cho quyết định `FAILURE_TO_RECEIVE` từ `SYSTEM` (`#240`).
- `12-shortfall-arbitrator-queue-desktop.png`, `12-shortfall-arbitrator-queue-mobile.png`: Hàng đợi `/disputes` của `ARBITRATOR` hiển thị hồ sơ `SHORTFALL` tự mở (`#240`).
- `13-other-breach-form-desktop.png`, `13-other-breach-form-mobile.png`: Form "Báo vi phạm khác" (`LATE_DELIVERY`/`SIDE_SELLING`/`WRONGFUL_REJECTION`, mức độ, upload bằng chứng, ghi chú VIAC/toà án) (`#240`).
- `14-replacement-propose-form-desktop.png`, `14-replacement-propose-form-mobile.png`: Form "Đề xuất thay thế hợp đồng" điền sẵn điều khoản cũ với `listingId` giữ nguyên (`#243`).
- `15-replacement-counterparty-desktop.png`: Banner đề xuất thay thế phía bên kia kèm link sang bản nháp và nút "Đồng ý thay thế" (`#243`).
- `16-replacement-draft-signed-desktop.png`: Bản nháp thay thế ở trạng thái `SIGNED` hiện link "Thay thế hợp đồng #…" và "Chờ hoàn tiền hợp đồng cũ" (`#243`).
- `16-replacement-old-pending-desktop.png`, `16-replacement-old-pending-mobile.png`: Hợp đồng cũ ở trạng thái `REPLACEMENT_PENDING` ("Đang thay thế") readonly kèm link sang hợp đồng mới (`#243`).
