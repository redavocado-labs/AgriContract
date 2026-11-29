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
| Buyer/Seller/OPERATOR — xem đợt nộp tiền thất bại & hạn khắc phục (`#239`, D117) | `GET M` (`fundingCure` đề xuất) | **Mock theo YAML + đề xuất `fundingCure` trên `MilestoneDetailResponse`.** Hiện lý do (`INSUFFICIENT_BALANCE`, `BANK_UNAVAILABLE`…), đếm ngược `cureDeadline` hoặc trạng thái tạm dừng khi lỗi kỹ thuật, và hậu quả tự quy lỗi buyer (`FUNDING_FAILURE`). |
| OPERATOR — danh sách đợt nộp tiền thất bại (`/operations/milestone-funding`, lazy) (`#239`) | `GET /api/v1/operations/milestones/funding-failed` *(đề xuất)* | **Mock DEV.** Hàng đợi liệt kê đợt `FUNDING_FAILED` (chỉ role `OPERATOR`), bấm vào chi tiết đợt để xử lý. |
| OPERATOR — thử khoá lại tiền đợt trong trang chi tiết đợt (`#239`, D117) | `POST M/funding/retry` | **Mock theo YAML** (BE đang làm ở `#239`). Cập nhật trạng thái về `FUNDING_PENDING`, giữ nguyên ngày khắc phục còn lại nếu buyer vẫn thiếu tiền. |
| Seller — khai bất khả kháng cho từng đợt `CREATED`/`IN_PROGRESS` (`#244`, D120) | `POST M/evidence`, `POST M/force-majeure` | **Mock theo YAML.** Upload bằng chứng qua `useEvidenceSlot`, dialog hậu quả Điều 156/351 BLDS 2015, consent **tạm** (xem mục dưới). |
| ARBITRATOR — hàng đợi bất khả kháng (`/disputes/force-majeure`, lazy) (`#244`) | `GET /api/v1/arbitration/force-majeure` *(đề xuất)* | **Mock DEV.** Danh sách đợt `FORCE_MAJEURE_PENDING_REVIEW` (chỉ role `ARBITRATOR`), link sang chi tiết đợt xem bằng chứng và xét duyệt. |
| ARBITRATOR — chấp nhận/bác bất khả kháng trong chi tiết đợt (`#244`, D120) | `POST M/force-majeure/resolve` | **Mock theo YAML.** Hiện bằng chứng + thời điểm khai, chọn `APPROVED`/`REJECTED`, consent **tạm**, dialog xác nhận. |
| Kết quả quyết định BF-04/BF-05 (`#240`) | `GET M`, `GET C`, `GET /api/v1/arbitration/breach-cases` | Bổ sung hiển thị `decisionSource` (`SYSTEM`, `ARBITRATOR`, `INSPECTOR_L1_5`, `INSPECTOR_L2`, `MUTUAL`) và `breachReasonCode` (`NON_DELIVERY`, `LATE_DELIVERY`, `SHORTFALL`, `FUNDING_FAILURE`…) trong `RemedyDecisionDetails`, `BreachCasePanel`, và tiêu đề vụ việc `/disputes`. Mock bổ sung fixture `SYSTEM` + `NON_DELIVERY`. |

## Consent tạm cho `#244` (chờ PR docs chốt chính thức)

Các chuỗi statement và công thức `presentedContentHash` cho `CLAIM_FORCE_MAJEURE` và `RESOLVE_FORCE_MAJEURE` đang đặt tập trung tại một chỗ ở `frontend/src/features/milestones/lib/milestone-consent.ts` (đánh dấu `TEMPORARY (#244)`):
- `CLAIM_FORCE_MAJEURE|milestoneId|evidenceFileId`
- `RESOLVE_FORCE_MAJEURE|milestoneId|decision`

Khi PR docs của `#244` chốt câu consent và công thức hash chính thức vào `milestone-escrow-phase2-design.md` §3.2.3, chỉ cần cập nhật đúng hàm `milestoneStatement` và `consentContent` trong file đó.

## BE cần bổ sung (đã comment đề xuất shape vào `#239` và `#244`)

1. **`#239` (`contract-service`):**
   - Bổ sung endpoint hàng đợi OPERATOR `GET /api/v1/operations/milestones/funding-failed` (phân trang `page`, `size`, role `OPERATOR`), trả `{ contractId, milestoneId, milestoneIndex, batchAmount, fundingScheduledDate, failedAt, cureDeadline, curePaused, failureReason }`.
   - Bổ sung block `fundingCure` (`{ failedAt, cureDeadline, curePaused, failureReason }`) vào `MilestoneDetailResponse` để trang chi tiết đợt hiện đúng hạn khắc phục còn lại (hoặc trạng thái tạm dừng khi lỗi hệ thống) và lý do thất bại.
2. **`#244` (`contract-service`):**
   - Bổ sung endpoint hàng đợi ARBITRATOR `GET /api/v1/arbitration/force-majeure` (phân trang `page`, `size`, role `ARBITRATOR`), trả `{ forceMajeureClaimId, contractId, milestoneId, milestoneIndex, milestoneStatus, fundingStatus, evidenceFileId, claimedAt, expectedDeliveryDate }`.
   - Bổ sung block `forceMajeure` (`{ forceMajeureClaimId, evidenceFileId, claimedAt, decision, resolvedAt }`) vào `MilestoneDetailResponse`.
   - Cho phép `uploadMilestoneEvidence` nhận file của `SELLER` khi đợt ở trạng thái `CREATED` (khớp D120 khai sớm trước khi khoá tiền).
   - Chốt câu consent + công thức hash cho `CLAIM_FORCE_MAJEURE` / `RESOLVE_FORCE_MAJEURE` trong docs PR `#244` (và làm rõ `breachCaseId` nếu mở contest quyết định FM trên UI theo thiết kế §5).

## Kiểm thử và đo bundle

Chạy trong `frontend/` sau lần sửa cuối:

| Lệnh | Kết quả |
|---|---|
| `npm run lint` | Pass (0 lỗi; 4 cảnh báo Fast Refresh cũ trong `shared/ui`). |
| `npm run typecheck` | Pass (`tsc -b`). |
| `npm run check:architecture` | Pass (`280` modules). |
| `npm run check:contracts` | Pass (`3/3` trong `tests/frozen-contracts.test.ts`). |
| `npm test` | Pass (`28/28` files, `230/230` tests — gồm `bf05-remedy-labels`, `bf05-termination`, `bf05-funding-cure`, `bf05-force-majeure`). |
| `npm run build` | Pass (`706` modules transformed). |
| `npm run check:bundle` | `initial`: `182,318 B` gzip (`<= 205,000 B`); `largestDeferredGzip`: `23,035 B` (`<= 30,000 B`); `deferred`: `216,064 B` gzip; **tổng**: `398,382 B` gzip (vượt ngưỡng `395,000 B` hiện tại đúng `3,382 B` — nhờ Kai nâng ngưỡng `totalLimit` trong `check-bundle.mjs` lên `405,000 B` theo D110 trước khi merge). |
| `npm run test:e2e` | Pass (`24/24` Playwright specs — gồm 3 luồng BF-05 trong `tests/qa/bf05-flows.pw.ts`). |

## Ảnh chụp (lưu ngoài repo tại `~/Documents/capstone docs/UI/bf05/`)

- `01-termination-options-desktop.png`, `01-termination-options-mobile.png`: Chi tiết hợp đồng có mục Chấm dứt theo thoả thuận + Quyền chấm dứt do vi phạm (`#242`).
- `02-termination-breach-modal-desktop.png`: Hộp thoại xác nhận hậu quả tiền khi chấm dứt do vi phạm (`#242`).
- `03-termination-pending-money-desktop.png`, `03-termination-pending-money-mobile.png`: Hợp đồng đang chấm dứt chờ tiền về + quyết định `SYSTEM` (`#242`, `#240`).
- `04-funding-failed-detail-desktop.png`, `04-funding-failed-detail-mobile.png`: Chi tiết đợt `FUNDING_FAILED` cho OPERATOR (lý do lỗi, hạn khắc phục còn lại, hậu quả, nút thử khoá lại) (`#239`).
- `05-operator-funding-queue-desktop.png`, `05-operator-funding-queue-mobile.png`: Hàng đợi đợt nộp tiền thất bại của OPERATOR (`/operations/milestone-funding`) (`#239`).
- `06-force-majeure-claim-desktop.png`, `06-force-majeure-claim-mobile.png`: Form khai bất khả kháng cho Seller trên đợt `CREATED` (`#244`).
- `07-arbitrator-fm-queue-desktop.png`, `07-arbitrator-fm-queue-mobile.png`: Hàng đợi bất khả kháng chờ xét của ARBITRATOR (`/disputes/force-majeure`) (`#244`).
- `08-arbitrator-fm-review-desktop.png`, `08-arbitrator-fm-review-mobile.png`: Chi tiết đợt `FORCE_MAJEURE_PENDING_REVIEW` với bằng chứng và form duyệt/bác của ARBITRATOR (`#244`).
- `09-system-remedy-nondelivery-desktop.png`, `09-system-remedy-nondelivery-mobile.png`: Màn quyết định Rổ A `SYSTEM` với lý do `NON_DELIVERY` (`#240`).
