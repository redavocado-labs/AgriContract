# ux.md — Experience principles

## 1. Users and what they need most

| User | Device | Needs most | Design consequence |
|---|---|---|---|
| Seller (cooperative, smallholder, collector) | Android phone, outdoors, weak signal | What to do today, when they get paid, whether their plots pass | Landing page is **To-do**. Big buttons, 16 px text, little jargon. One task per page. |
| Buyer (trader, roaster, exporter) | Desktop | Compare lots, price vs reference, plot traceability, confirm receipt | Marketplace with clear filters, uniform listing cards, trial quote before goods are held. |
| Inspector | Phone at the warehouse | Where to go, what to measure, report deadline | One column, one task, no party names. |
| Operator / Arbitrator / Admin | Desktop | Queues, oldest first, never typing UUIDs | `/operations`: queue counters, then item list, then one page per item. |

## 2. Five principles

1. **Whose turn, and until when.** Every page with pending work opens with `NextStep`. Copy is an action ("Cân hàng mốc 2" / Weigh milestone 2) with a deadline and time left.
2. **Money is always clear.** Full amounts, never abbreviated, with state (locked / paid / refunded). Before any action that holds or forfeits money, the confirmation states the amount and the consequence.
3. **One page, one job.** Users never scroll past unrelated information to find the button they need.
4. **The server decides.** Only show allowed actions. No mysterious grey buttons: if something is not possible, say why and how to fix it (from `getMyEligibility`).
5. **Vietnamese first.** Short sentences, concrete actions, no enum codes, no technical names.

## 3. When to split into a separate page

Split into its own page with its own URL when **any** of these is true:

- The screen has **more than one form** (weighing and force-majeure are two forms, so force-majeure is its own page).
- The main column has **more than three content cards**.
- A part is only for **one role** or **one state** (disputes only exist when there is a dispute).
- A part is an **unbounded list** (history, files, statements) → a paginated tab child route.
- Users need to **share a link** straight to that part (one milestone, one plot).

Already applied in the design:

| Before | After |
|---|---|
| Contract detail: 3 milestones with forms, money, terms, other actions on one page | **Overview** (milestone list + money + key terms) → **One milestone** (progress + exactly one task + milestone info) |
| Plots: list and detail side by side | **Plot list** → **One plot** (map, 3 EUDR layers, conclusions) |
| Home: tasks + money + calendar + contract table | **To-do** + money + calendar; the contract table moves to the Contracts page |
| Operator: one page per queue, no overview | **`/operations` Today's queues** (counters + 5 oldest items) → one page per queue |

## 4. Where things go so users never hunt

| Thing | Fixed position |
|---|---|
| Page's primary action | Right side of `PageHeader` (desktop); under the title, full width (phone). Only one. |
| Work waiting on the viewer | `NextStep` right under `PageHeader`. |
| Secondary or dangerous actions | "Thêm" (More) button in `PageHeader` opening a `DropdownMenu`. Never laid out on the page. |
| Money | Side column on desktop; after the main content on phones. With a "Chi tiết" (Details) link to the Money tab. |
| Navigation between contract facets | Tab bar right under `NextStep`: Tổng quan · Tiền · Hồ sơ · Lịch sử · Vi phạm. |
| Going back | Breadcrumb at the top of `PageHeader`. No separate "Back" button. |
| List filters | Left (desktop); collapsible block on top (phone). Reflected in the URL. |
| Field error messages | Directly under the field, `danger` colour, with how to fix it. |
| App menu order | Daily items first without a heading, then grouped by section in `app-nav.ts`; roles with 7 items or fewer stay flat. Groups are dropdowns: all open in menus up to 12 items; longer menus open only the current page's group. The user's choice is remembered, and the current group always opens. |
| Upcoming features (RFQ, messaging, organisation) | Menu item in italics with a "Sắp có" (Coming soon) tag; never links to an empty page. |

## 5. States of every page

| State | Display |
|---|---|
| Loading | Skeleton that keeps the exact layout (no layout jump when data arrives). Whole page (session check, page code): `PageLoading`. |
| Empty | One explanatory sentence + one action. E.g. "Bạn chưa có lô đất nào. Lô đất là điều kiện để đăng tin bán." + "Thêm lô đất". |
| Network error or 503 | "Chưa kết nối được. Dữ liệu của bạn vẫn an toàn." (Could not connect. Your data is safe.) + "Thử lại" (Retry). |
| 403 | "Bạn không có quyền xem trang này." (You do not have access to this page.) + back to the role's home. |
| 409 | Refetch, show "Thông tin vừa thay đổi, đã cập nhật." |
| Data | As designed. |

## 6. Confirmation and OTP

- Signing, conceding a dispute, settlement, cancelling activation, confirming a mutual termination (`confirmMutualTermination`) and terminating for breach (`executeTermination`): always OTP (`initiate…` then the confirm/execute call carrying the OTP; D137).
- Proposing a mutual termination: consent checkbox only, no OTP (the other party still has to confirm; D137).
- Submitting an inspection report: **no OTP**. The INSPECTOR needs a fresh login (step-up, session not older than 1800 s); if it is older, send them to log in again, then submit.
- The confirmation screen has 3 parts: **what is about to happen**, **consequences** (amount, who loses a deposit, whether reputation gets locked), **a confirm button labelled with the action itself** ("Ký hợp đồng" / Sign contract), never a generic "OK".
- No confirmation for harmless actions (save listing, filter, switch tab).

## 7. Copy (Vietnamese)

- Address the viewer by role: "bạn" (you), "người mua" (buyer), "người bán" (seller). Never "BUYER".
- Task copy starts with a verb ("Cân hàng mốc 2"). Status copy has a clear subject ("Người mua đã nhận hàng 27/11" / Buyer received the goods on 27/11).
- Every caption ≤ 2 sentences. Long legal text goes behind a "Tìm hiểu thêm" (Learn more) link.
- Forbidden: "Lỗi không xác định" (Unknown error), "Vui lòng thử lại sau" (Please try later) without a reason, API names, service names.
