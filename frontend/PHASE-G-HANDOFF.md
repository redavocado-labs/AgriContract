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
| Seller — khai bất khả kháng cho từng đợt `CREATED`/`IN_PROGRESS` (`#244`, D120) | `POST M/evidence`, `POST M/force-majeure` | **Mock theo YAML.** Upload bằng chứng qua `useEvidenceSlot`, dialog hậu quả Điều 156/351 BLDS 2015, consent **tạm** (xem mục dưới). |
| ARBITRATOR — hàng đợi bất khả kháng (`/disputes/force-majeure`, lazy) (`#244`) | `GET /api/v1/arbitration/force-majeure` *(đề xuất)* | **Mock DEV.** Danh sách đợt `FORCE_MAJEURE_PENDING_REVIEW` (chỉ role `ARBITRATOR`), link sang chi tiết đợt xem bằng chứng và xét duyệt. |
| ARBITRATOR — chấp nhận/bác bất khả kháng trong chi tiết đợt (`#244`, D120) | `POST M/force-majeure/resolve` | **Mock theo YAML.** Hiện bằng chứng + thời điểm khai, chọn `APPROVED`/`REJECTED`, consent **tạm**, dialog xác nhận. |
| Buyer — báo "Seller không giao hàng" quá hạn (`#240`) | `POST C/breach-cases` | **Mock theo spec #240.** Hiện khi đợt `IN_PROGRESS` và đã qua `effectiveDeliveryDeadline` (23:59:59.999 giờ VN); dialog xác nhận đúng chữ spec; trả `RESOLVED` + `decisionSource: "SYSTEM"`, `contestStatus: "OPEN"` (409 nếu đang có bất khả kháng chờ xét). |
| Seller — báo "Buyer không nhận hàng" quá hạn (`#240`) | `POST C/breach-cases` | **Mock theo spec #240.** Hiện khi đợt `SELLER_WEIGHED` và đã qua `sellerDeclaration.buyerReceiveWindowClosesAt`. Nếu có chứng từ giao hàng -> `RESOLVED` (`SYSTEM`, buyer được phản đối); nếu chỉ có phiếu cân -> `REPORTED` (báo chuyển Arbitrator). Màn Buyer hiện chứng từ giao hàng seller đã nộp + nút Phản đối kèm hạn. |
| Giao thiếu >5% (`SHORTFALL`) tự mở & xét xử Rổ B (`#240`) | `GET /api/v1/arbitration/breach-cases`, `POST C/breach-cases/{id}/review`, `.../resolve` | **Mock theo spec #240.** Server tự mở `requestedBy: "SYSTEM"`, `status: "REPORTED"`, `breachReasonCode: "SHORTFALL"` sau khi tất toán; hiện trên trang đợt (banner mức phạt tính trên phần thiếu) và hàng đợi `/disputes` cho `ARBITRATOR` phán quyết trực tiếp. |
| Nhãn lý do vi phạm & nguồn quyết định (`#240`) | `GET M`, `GET C`, `GET /api/v1/arbitration/breach-cases` | Bổ sung giá trị `decisionSource = "SYSTEM"` với nhãn `"Hệ thống tự kết luận (quá hạn)"`; cập nhật nhãn `NON_DELIVERY = "Không giao hàng"`, `FAILURE_TO_RECEIVE = "Không nhận hàng"`, `SHORTFALL = "Giao thiếu"` ở mọi màn hiển thị quyết định, hồ sơ tranh chấp và `/disputes`. |

## Consent tạm cho `#244` (chờ PR docs chốt chính thức)

Các chuỗi statement và công thức `presentedContentHash` cho `CLAIM_FORCE_MAJEURE` và `RESOLVE_FORCE_MAJEURE` đang đặt tập trung tại một chỗ ở `frontend/src/features/milestones/lib/milestone-consent.ts` (đánh dấu `TEMPORARY (#244)`):
- `CLAIM_FORCE_MAJEURE|milestoneId|evidenceFileId`
- `RESOLVE_FORCE_MAJEURE|milestoneId|decision`

Khi PR docs của `#244` chốt câu consent và công thức hash chính thức vào `milestone-escrow-phase2-design.md` §3.2.3, chỉ cần cập nhật đúng hàm `milestoneStatement` và `consentContent` trong file đó.

## BE cần bổ sung / đang chờ merge

1. **`#239` (`contract-service`, Kai đang làm):**
   - `MilestoneResponse` bổ sung `fundingFailureReason` và `fundingCure: { status: RUNNING | PAUSED | BREACH_DECIDED, deadline }` (hiện đang mock theo shape Kai chốt; `POST .../funding/retry` đã có thật, trả `204` hoặc `409 MILESTONE_FUNDING_NOT_RETRYABLE`).
   - Endpoint hàng đợi OPERATOR: `GET /api/v1/contracts/milestone-funding-failures?page=&size=` (`items`, `page`, `size`, `totalElements`) — hiện đang mock đúng shape này.
2. **`#244` (`contract-service`, đã comment đề xuất shape vào `#244`):**
   - Bổ sung endpoint hàng đợi ARBITRATOR `GET /api/v1/arbitration/force-majeure` (phân trang `page`, `size`, role `ARBITRATOR`), trả `{ forceMajeureClaimId, contractId, milestoneId, milestoneIndex, milestoneStatus, fundingStatus, evidenceFileId, claimedAt, expectedDeliveryDate }`.
   - Bổ sung block `forceMajeure` (`{ forceMajeureClaimId, evidenceFileId, claimedAt, decision, resolvedAt }`) vào `MilestoneDetailResponse`.
   - Cho phép `uploadMilestoneEvidence` nhận file của `SELLER` khi đợt ở trạng thái `CREATED` (khớp D120 khai sớm trước khi khoá tiền).
   - Chốt câu consent + công thức hash cho `CLAIM_FORCE_MAJEURE` / `RESOLVE_FORCE_MAJEURE` trong docs PR `#244` (và làm rõ `breachCaseId` nếu mở contest quyết định FM trên UI theo thiết kế §5).

3. **`#240` (`contract-service`, đang implement phía BE):**
   - Bổ sung field nullable `sellerDeclaration.buyerReceiveWindowClosesAt` (UTC instant) vào `MilestoneDetailResponse`.
   - Cho phép `BreachCase.decisionSource` nhận giá trị `"SYSTEM"` trong schema/YAML và mở `POST C/breach-cases` hỗ trợ `NON_DELIVERY` / `FAILURE_TO_RECEIVE` theo đúng spec `#240` + `GET /api/v1/arbitration/breach-cases` trả kèm các hồ sơ `REPORTED` (kể cả `SHORTFALL` tự mở và `FAILURE_TO_RECEIVE` thiếu chứng từ).

## Kiểm thử và đo bundle

Chạy trong `frontend/` sau lần sửa cuối:

| Lệnh | Kết quả |
|---|---|
| `npm run lint` | Pass (0 lỗi; 4 cảnh báo Fast Refresh cũ trong `shared/ui`). |
| `npm run typecheck` | Pass (`tsc -b`). |
| `npm run check:architecture` | Pass (`282` modules). |
| `npm run check:contracts` | Pass (`3/3` trong `tests/frozen-contracts.test.ts`). |
| `npm test` | Pass (`29/29` files, `236/236` tests — gồm `bf05-remedy-labels`, `bf05-termination`, `bf05-funding-cure`, `bf05-force-majeure`, `bf05-overdue-breach`). |
| `npm run build` | Pass (`707` modules transformed). |
| `npm run check:bundle` | `initial`: `182,318 B` gzip (`<= 205,000 B`); `largestDeferredGzip`: `23,035 B` (`<= 30,000 B`); `deferred`: `218,773 B` gzip; **tổng**: `401,091 B` gzip (vượt ngưỡng `395,000 B` hiện tại đúng `6,091 B` — nhờ Kai nâng ngưỡng `totalLimit` trong `check-bundle.mjs` lên `405,000 B` hoặc `410,000 B` theo D110 trước khi merge). |
| `npm run test:e2e` | Pass (`27/27` Playwright specs — gồm 6 luồng BF-05 trong `tests/qa/bf05-flows.pw.ts`). |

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
