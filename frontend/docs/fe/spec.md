# spec.md — Screen specifications

Each section is the source of truth for one screen. A screen without a section is **not built**: write the section first (template at the end), get it approved, then code.

**Design reference.** Every section links to its artboard on the design canvas "AgriContract — Thiết kế web": `https://claude.ai/artifact/9YtEidL5r8v2GHcvobS7xx#artboard-<Name>`. Desktop artboards are `<Name>`, phone artboards are `<Name>Phone`. The canvas shows layout and hierarchy; numbers (container widths, routes) follow `layout.md` and `ia.md` when they differ. If you cannot open the canvas, the tables below are complete on their own.

Rules common to every screen: shell per `layout.md` §2, all 4 states per `ux.md` §5, copy and formatting per `style.md` §6–7. All quoted UI strings are Vietnamese and must be used as written; the English in brackets is for understanding only.

---

## S-01 Coffee marketplace

- **Route:** `/listings` · **Roles:** everyone (signed-in users also see seller reputation)
- **Design:** `#artboard-Market`, `#artboard-MarketPhone`
- **Goal:** find a suitable listing and open it.
- **API:** `searchListings` (parameters from the URL), `listPriceOverview`, `getPlatformStats`.

| Order | Block | Component | `sm` (390) |
|---|---|---|---|
| 1 | Top navigation | `SiteHeader active="listings"` | Logo + "Đăng nhập"; search moves to row 2; tabs scroll |
| 2 | Title + 3 totals | `h1` (display) + `StatTile ×3` | **Hide the 3 totals** (M-01) |
| 3 | Today's reference prices | `PriceStrip` | Horizontal scroll |
| 4 | Filters | `FilterPanel` (left column 288) | Collapsible block, **closed by default**, above the list |
| 5 | Result count + sort | grid `1fr auto` | Unchanged |
| 6 | Results | `ListingCard ×n` | Compact: image 72, price and buttons drop below full width |
| 7 | Pagination | `Pagination` | Unchanged |

- **Actions:** "Xem chi tiết" (View details) → S-02; save listing (`saveListing`, signed-in buyer; signed-out → login then return).
- **Empty:** "Không có tin phù hợp với bộ lọc." (No listings match the filters) + "Xoá lọc" (Clear filters).
- **Acceptance:**
  - [ ] Filters, sort and page live in the URL; reload keeps them.
  - [ ] `reputationStatus = UNAVAILABLE` still shows results, hides scores, shows no error.
  - [ ] EUDR badges use exactly the 4 labels in `style.md` §6.

## S-02 Listing detail and trial quote

- **Route:** `/listings/:id` (the quote panel is reused on `/contracts/new`) · **Roles:** anyone can view; only KYC-verified buyers can quote and send an offer.
- **Design:** `#artboard-Listing`, `#artboard-ListingPhone`, component `#artboard-QuotePanel`
- **API:** `getListing`, `getPublicUser`, `getPublicReputationSummary`, `getPriceHistory`, `quoteContractTerms`, `createContract`.

| `lg` order | Main column | Side column 384 |
|---|---|---|
| 1 | `PageHeader` (breadcrumb, 2 badges, product name, seller · region) | — |
| 2 | Images (cover `2fr` + column of 2) | `QuotePanel` |
| 3 | Card "Chất lượng cam kết" (Committed quality, 4 cells) | |
| 4 | Card "Lô đất và sàng lọc rừng" (Plots and forest screening: map + `PlotRow ×n`) | |
| 5 | Card "Giá chào so với tham khảo" (Asking vs reference price, 30-day chart) | |
| 6 | Seller card (`KeyValueList`: reputation, completed, breaches) | |

- **`sm`:** PageHeader → **price summary card + "Báo giá" (Quote) button** that scrolls to the quote panel → cover image → quality (2 cells per row) → plots → chart → seller → `QuotePanel` at the end.
- **QuotePanel:**
  - Quantity input → call `quoteContractTerms` (400 ms after the last keystroke) → show total value, deposit, lock per milestone, max penalty.
  - Choose 1–4 milestones → expected schedule.
  - Outside `[minOrderQuantity, quantityAvailable]` → red border, reason sentence, disabled button.
  - Quote returns `problems` → show each right above the submit button.
  - Button label is one prebuilt string: "Gửi đề nghị · giữ 12.000 kg" (Send offer · hold 12,000 kg) (M-10).
  - Submit → `createContract` with `listingVersionToken` → go to `/contracts/:id/sign`.
- **Specific error:** 409 `LISTING_VERSION_MISMATCH` → "Tin bán vừa được cập nhật. Đã tải lại giá mới, bạn kiểm tra rồi gửi lại." (The listing just changed. New prices loaded; check and resend.)
- **Acceptance:**
  - [ ] No technical text on screen (C-06).
  - [ ] Seller card never uses 3 tiles side by side at any size (M-01).

## S-03 To-do (workspace home)

- **Route:** `/workspace` · **Roles:** buyer, seller
- **Design:** `#artboard-Home`, `#artboard-HomePhone`
- **API:** `listMyContractTasks`, `getMyEligibility`, `getMyEscrowSummary`.

| Order | Block | Component |
|---|---|---|
| 1 | Title "Hôm nay có N việc đến lượt bạn" (Today you have N tasks) + button "Đăng tin bán mới" (New listing, seller) / "Tìm hàng" (Find goods, buyer) | `PageHeader` |
| 2 | Eligibility warning (if any) | `NextStep tone="warn"` |
| 3 | Main: to-do list, nearest deadline first + link "Xem tất cả hợp đồng" (All contracts) | card + `ActionRow ×n` |
| 4 | Side: money this month (locked / received / refunded) | card + `KeyValueList` |
| 5 | Side: next 14 days (`upcoming`) | card + date list |

- **Task mapping:** `SIGN` → "Ký hợp đồng" → `/contracts/:id/sign`; `WEIGH` → "Cân hàng mốc N" → milestone page; `RECEIVE` → "Ghi nhận đã nhận hàng"; `CONFIRM_OR_FLAG` → "Xác nhận hoặc báo vấn đề"; `RESPOND_TO_FLAG` → "Phản hồi báo vấn đề"; `CURE_FUNDING` → "Nạp tiền mốc N"; `CONFIRM_TERMINATION` / `CONFIRM_REPLACEMENT` → "Xác nhận chấm dứt / thay hợp đồng".
- **Deadline tone:** < 24 h `fail`, < 3 days `warn`, otherwise `neutral`.
- **Empty:** "Không có việc nào đến lượt bạn." (Nothing is waiting on you) and show the 14-day block in the main column.
- **Not here:** the contract table (it lives on `/contracts`).

## S-04 Contract overview

- **Route:** `/contracts/:id` · **Roles:** both parties of the contract
- **Design:** `#artboard-Contract`, `#artboard-ContractPhone`
- **API:** `getContract` (incl. `nextStep`, `availableActions`, `milestones`), `getContractEscrow`.

| Order | Block | Component |
|---|---|---|
| 1 | Breadcrumb · status badge + your role · goods · counterparty + signing date · "Thêm" (More) button | `PageHeader` (+ `DropdownMenu` from `available-actions.ts`) |
| 2 | Whose turn | `NextStep` (from `nextStep`) |
| 3 | Tabs: Tổng quan · Tiền · Hồ sơ · Lịch sử · Vi phạm (Overview · Money · Files · History · Breaches) | `TabsUnderline` (child routes `/money`, `/files`, `/history`, `/breaches`) |
| 4 | Main: milestones (the one needing action is highlighted) | card + `ActionRow ×3` |
| 5 | Side: money (locked / paid / not yet locked) | `KeyValueList` |
| 6 | Side: key terms (total value, unit price, quality, delivery point) + "Toàn bộ" (All) | `KeyValueList` |

- **Not on this page:** milestone forms, a list of secondary actions, full terms, history, files. Those live on child pages.
- **Acceptance:**
  - [ ] The "Thêm" menu only lists items allowed by `available-actions.ts`; hide the button when empty.
  - [ ] When status is `SIGNED`/`OFFERED`, `NextStep` links to `/contracts/:id/sign`, not to a milestone.

## S-05 One milestone

- **Route:** `/contracts/:id/milestones/:milestoneId` · **Roles:** both parties
- **Design:** `#artboard-Milestone`, `#artboard-MilestonePhone`
- **API:** `getMilestoneDetail` (incl. `availableActions`, `nextStep`) and exactly one write for the current step.

| Order | Block |
|---|---|
| 1 | `PageHeader` (Hợp đồng / HĐ-… / Mốc N; status badge + money badge) |
| 2 | `Stepper`, 5 steps: Khoá tiền → Cân → Nhận hàng → Xác nhận đạt → Trả tiền (Lock funds → Weigh → Receive → Confirm → Pay out) |
| 3 | Main: card "Việc của bạn" (Your task) with a 2 px `action` border, **exactly one form** for the current step |
| 4 | Side: milestone info (`KeyValueList`), files of this milestone |

- **Form per step:**

| Step / role | Form | API |
|---|---|---|
| Seller, `IN_PROGRESS` | Weighed quantity + weigh ticket | `uploadMilestoneEvidence` → `recordSellerWeighed` |
| Buyer, `SELLER_WEIGHED` | Received weight (kg) + weigh-ticket photo (+ optional delivery certificate) + consent checkbox | `uploadMilestoneEvidence` → `recordBuyerReceipt` (`buyerReceivedWeight`, `buyerEvidenceFileId`, `consent`) |
| Buyer, `BUYER_RECEIVED` | Two buttons: "Hàng đạt" (Goods OK) / "Báo vấn đề" (Report issue; opens a child page) | `confirmMilestoneClean` / `flagMilestoneIssue` |
| Seller, `AWAITING_SELLER_RESPONSE` | Accept or dispute with evidence | `respondToMilestoneFlag` |
| Not your turn | No form; card "Đang chờ <who> · hạn <…>" (Waiting on <who> · due <…>), tone neutral | — |

- **Force majeure:** text link "Không giao được vì bất khả kháng?" (Cannot deliver due to force majeure?) under the form → child page. Never a second button.
- **Acceptance:**
  - [ ] The page never has more than one form.
  - [ ] Confirm button is full width at `sm`; 240 px wide at `lg`.

## S-06 Plot list

- **Route:** `/seller/plots` · **Role:** seller
- **Design:** `#artboard-Plots`
- **API:** `listMyPlots` (filters `reviewStatus`, `geoVerificationStatus`).
- **Blocks:** `PageHeader` (button "Thêm lô đất" / Add plot) → `NextStep` if a plot needs documents → card with filter chips (horizontal scroll) and `PlotRow ×n`.
- **Empty:** "Bạn chưa có lô đất nào. Mỗi tin bán cần ít nhất một lô đã kiểm tra." (You have no plots yet. Every listing needs at least one checked plot.) + "Thêm lô đất".

## S-07 One plot

- **Route:** `/seller/plots/:id` · **Role:** the seller who owns the plot
- **Design:** `#artboard-PlotDetail`, `#artboard-PlotDetailPhone`
- **API:** `getMyPlot` · `uploadCadastralExtract` · `submitFieldPhoto` · three-layer EUDR (no API yet: MSW handler `TODO(api): eudr-layers`).
- **Blocks:** `PageHeader` (secondary button "Sửa lô" / Edit plot) → `NextStep` (documents needed) → main: map 280 px tall + card "Ba lớp kiểm tra" (Three screening layers) → side: "Kết luận hiện tại" (Current conclusions: EUDR, seller responsibility, land use, one `StatusBadge` each) + "Đang dùng trong" (Used in).
- **Business display rule:** a local authority letter proves legality but **never** turns the EUDR conclusion into a pass on its own (decision 01/12 §5). The three conclusions are always shown separately.
- **Acceptance:** [ ] With an open review, "Sửa lô" is disabled with a reason (`PLOT_UNDER_REVIEW`).

## S-08 Today's queues (operations)

- **Route:** `/operations` · **Role:** Operator
- **Design:** `#artboard-Console`
- **Blocks:** `PageHeader` (secondary button "Tìm hợp đồng" / Find contract) → 8 `StatTile` (4 columns `lg`, 2 columns `sm`), each linking to its queue → card "Việc cũ nhất trên mọi hàng đợi" (Oldest items across queues, `ActionRow ×5`).
- **Not here:** the full KYC table or the failed-money table (each queue has its own page).

## S-09 Inspection assignments (phone)

- **Route:** `/inspections` · **Role:** inspector
- **Design:** `#artboard-Inspector`
- **Blocks:** brand-coloured header → status chips → card for the pending assignment (product, warehouse address, 3 quality limits, deadline, 3-step progress, button "Tiếp tục" / Continue) → list of submitted or ended assignments.
- **Rule:** never show party names, accusations or reputation scores.

---

## Template for a new screen

```md
## S-xx <Screen name>
- Route: · Roles: · Goal (one sentence):
- Design: #artboard-<Name>, #artboard-<Name>Phone
- API: (operationId + status: live / planned / no API)
| Order | Block | Component | sm (390) |
- Actions: (from which available action → where it goes)
- Empty / specific errors:
- Not here: (what belongs on other pages)
- Acceptance: [ ] ...
```
