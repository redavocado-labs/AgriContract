# style.md — Tokens and display conventions

Source: the design system on the canvas "AgriContract — Thiết kế web", pages 1 and 4. Everything here is a **token**: code references token names (Tailwind classes generated from CSS variables), never raw numbers or hex (rule S-01).

## 1. Why these choices

Users are coffee cooperatives and smallholders in the Central Highlands (mostly on phones, outdoors, weak signal), traders and exporters (desktop), and internal staff (desktop). The platform holds real money in escrow, so the UI must feel **as serious as a bank** while staying close to agriculture:

- Warm paper background and coffee-leaf green: familiar, not flashy.
- One typeface designed for Vietnamese, so stacked diacritics (ễ, ặ, ổ) are never clipped.
- Status colours fully separate from the brand colour, and always paired with text.

## 2. Colour

### Ground and text

| Token | Hex | Use |
|---|---|---|
| `bg-page` | `#F6F5F1` | Page background |
| `bg-surface` | `#FFFFFF` | Cards, inputs, light menu |
| `bg-subtle` | `#FAFAF7` | Cells inside cards, schedule rows |
| `bg-muted` | `#F1F0EC` | Unselected chips, note boxes |
| `line` | `#E2DFD6` | 1 px card border |
| `line-soft` | `#ECEAE2` | Dividers between rows in a card |
| `line-strong` | `#C9C5B9` | Input borders, secondary buttons |
| `ink` | `#1A1D1B` | Primary text |
| `ink-2` | `#3F4540` | Secondary text (descriptions, meta) |
| `ink-3` | `#4A504B` | Small secondary text (field labels, captions) |

Never use text lighter than `ink-3` (rule A-03).

### Brand

| Token | Hex | Use |
|---|---|---|
| `brand` | `#1F5A43` | Primary buttons, links, active menu item |
| `brand-hover` | `#163F2F` | Hover/pressed primary button |
| `brand-tint` | `#E3F0E8` | Active menu background, selected toggle |
| `brand-cherry` | `#B8432B` | **Only** the red dot in the logo |
| `console-bg` | `#1C2420` | Menu background for internal areas (`/operations`, `/disputes`, `/admin`) |

### Status tones (only via `StatusBadge` / `Banner`)

| Tone | Background | Text | When |
|---|---|---|---|
| `action` | `#E8EEFB` | `#1D46B8` | The viewer has to do something |
| `ok` | `#E3F0E8` | `#1F6B47` | Running normally, passed, done |
| `locked` | `#E8EAF5` | `#3B4A8C` | Money is held in escrow |
| `warn` | `#FBEEDC` | `#9A4A06` | Dispute, under verification, deadline close |
| `fail` | `#FBE4E1` | `#A3271A` | Failed, overdue |
| `neutral` | `#ECEBE6` | `#3F4540` | Ended, not started, informational |

`NextStep` uses tone `action` (border `#C6D3F2`) or `warn` (border `#EBC9A0`).

### Mapping to `src/index.css` (keep variable names, change values)

| Existing variable | Old value | New value | Design token |
|---|---|---|---|
| `--color-page-bg` | `#F8FAF9` | `#F6F5F1` | `bg-page` |
| `--color-surface` | `#FFFFFF` | `#FFFFFF` | `bg-surface` |
| `--color-surface-muted` | `#F1F5F4` | `#F1F0EC` | `bg-muted` |
| *(new)* `--color-surface-subtle` | — | `#FAFAF7` | `bg-subtle` |
| `--color-border` | `#E2E8F0` | `#E2DFD6` | `line` |
| *(new)* `--color-border-soft` | — | `#ECEAE2` | `line-soft` |
| `--color-border-strong` | `#CBD5E1` | `#C9C5B9` | `line-strong` |
| `--color-text-primary` | `#0F172A` | `#1A1D1B` | `ink` |
| `--color-text-secondary` | `#526378` | `#3F4540` | `ink-2` |
| `--color-text-muted` | `#5B6D82` | `#4A504B` | `ink-3` |
| `--color-primary` / `--color-ring` | `#15803D` | `#1F5A43` | `brand` |
| `--color-primary-tint` | `#DCFCE7` | `#E3F0E8` | `brand-tint` |
| `--color-success` / `-tint` / `-strong` | `#16A34A` / `#DCFCE7` / `#14532D` | `#1F6B47` / `#E3F0E8` / `#1F6B47` | tone `ok` |
| `--color-info` / `-tint` / `-strong` | `#2563EB` / `#DBEAFE` / `#1E40AF` | `#1D46B8` / `#E8EEFB` / `#173A99` | tone `action` |
| *(new)* `--color-locked` / `-tint` / `-strong` | — | `#3B4A8C` / `#E8EAF5` / `#2E3A70` | tone `locked` |
| `--color-warning` / `-tint` / `-strong` | `#D97706` / `#FEF3C7` / `#92400E` | `#9A4A06` / `#FBEEDC` / `#6B3A08` | tone `warn` |
| `--color-danger` / `-tint` / `-strong` | `#DC2626` / `#FEE2E2` / `#991B1B` | `#A3271A` / `#FBE4E1` / `#7E1D13` | tone `fail` |
| `--color-neutral` / `-tint` | `#94A3B8` / `#F1F5F9` | `#3F4540` / `#ECEBE6` | tone `neutral` |
| `--radius-md` | `12px` | `10px` | buttons, inputs |
| `--radius-lg` | `16px` | `14px` | cards |
| *(new)* `--color-console-bg` | — | `#1C2420` | internal menu |

In code use only the Tailwind classes generated from these variables (`bg-surface`, `text-text-secondary`, `border-border`…), never `bg-[#…]`.

## 3. Typography

- Typeface: **Be Vietnam Pro** 400/500/600/700 for all text (already loaded via `@fontsource`). Fallback `system-ui, sans-serif`.
- Contract codes, hashes, lookup codes: **JetBrains Mono** 400/500.
- All numbers use `tabular-nums`.

| Token | Size / line | Weight | Use |
|---|---|---|---|
| `display` | 34/42 (phone 26/32) | 700 | Public page titles |
| `h1` | 30/38 (phone 24/30) | 700 | App page titles (via `PageHeader`) |
| `h2` | 18/24 | 700 | Card titles |
| `h3` | 16/22 | 700 | List row titles |
| `body` | 16/26 | 400 | Paragraphs |
| `body-sm` | 15/22 | 400–600 | Descriptions, field labels |
| `meta` | 14/20 | 400 | Secondary info in a row |
| `caption` | 13/18 | 400–600 | Captions, deadlines |
| `micro` | 12/16 | 600 | Badge text, menu group labels (UPPERCASE, tracking 0.08em) |
| `money-lg` | 28/34 | 700 | Price in `QuotePanel` |
| `money` | 22/28 | 700 | Price on a listing card |

Declare in `@theme`: `--text-display`, `--text-h1`, `--text-h2`, `--text-h3`, `--text-body`, `--text-body-sm`, `--text-meta`, `--text-caption`, `--text-micro`, `--text-money`, `--text-money-lg` (each with its `--line-height`). Use `text-caption`, **not** `text-[13px]`.

Body text on phones is never below 15 px; inputs are always 16 px (prevents iOS zoom).

## 4. Spacing, radius, borders

- Spacing scale (px → Tailwind): 4 `1` · 8 `2` · 12 `3` · 16 `4` · 20 `5` · 24 `6` · 32 `8` · 48 `12` · 64 `16`.
- Radius: `rounded-sm` 8 (cells inside cards, small chips) · `rounded-md` 10 (buttons, inputs) · `rounded-lg` 14 (cards) · `rounded-full` (badges, filter chips). No `rounded-xl`, `rounded-2xl` or `rounded-[Npx]`.
- Borders are always 1 px. Exception: a card that needs the viewer's action uses a 2 px `action` border.
- No shadows on cards. Only dropdowns and dialogs: `0 8px 24px rgba(26,29,27,.12)`.

## 5. Buttons and inputs

| Kind | Style | Height |
|---|---|---|
| Primary (`default`) | `bg-primary`, white 600 text | 48 (`lg`, forms and phones), 44 (`default`, list rows) |
| Secondary (`outline`) | white, `border-border-strong`, `ink` 600 text | 44–48 |
| Link | `brand` 600 text, no border | touch area ≥ 44 |
| Danger (`destructive`) | bg `#FBE9E6` (`danger-tint`), border `#E8B4AC`, text `#9E2A1C` | 44 |
| Input | white, `border-border-strong`, `rounded-md`, 16 px text | 48 |

A disabled button uses bg `#8A9A92` and shows its reason right above it (e.g. "Ít nhất 5.000 kg" / At least 5,000 kg).

## 6. Copy for enum values (one shared helper, never re-implemented)

Labels are Vietnamese UI strings; use them exactly.

| Enum | Label | Tone |
|---|---|---|
| `OFFERED`, `NEGOTIATING` | Đang đàm phán (Negotiating) | neutral |
| `SIGNED` | Đã ký, chờ khoá cọc (Signed, awaiting deposit lock) | locked |
| `ACTIVE` | Đang thực hiện (In progress) | ok |
| `SETTLED` | Đã hoàn tất (Completed) | neutral |
| `TERMINATED` / `WITHDRAWN` / `SUPERSEDED` | Đã chấm dứt / Đã rút / Đã thay thế | neutral |
| `ACTIVATION_FAILED` | Kích hoạt thất bại (Activation failed) | fail |
| Milestone `CREATED` | Chưa bắt đầu (Not started) | neutral |
| Milestone `IN_PROGRESS` | Đang giao (Delivering) | ok |
| Milestone `SELLER_WEIGHED` | Đã cân (Weighed) | ok |
| Milestone `BUYER_RECEIVED` | Người mua đã nhận (Buyer received) | ok |
| Milestone `AWAITING_SELLER_RESPONSE` | Chờ người bán phản hồi (Awaiting seller response) | warn |
| Milestone `CONTESTED` | Đang tranh chấp (Disputed) | warn |
| Milestone `FORCE_MAJEURE_PENDING_REVIEW` | Chờ xét bất khả kháng (Force majeure under review) | warn |
| `fundingStatus` `LOCKED` | Tiền đã khoá (Funds locked) | locked |
| `fundingStatus` `FUNDING_FAILED` | Khoá tiền thất bại (Funding failed) | fail |
| Escrow `LOCKED` / `CLOSED` | Đang khoá / Đã đóng (Locked / Closed) | locked / neutral |

When `nextStep.waitingOn` is the viewer, the main label becomes "Đến lượt bạn …" (Your turn to …) with tone `action`, regardless of `status`.

EUDR (decision 01/12 §5; needs a new `eudr_status` API field):

| Value | Label | Tone |
|---|---|---|
| PASS | Đạt sàng lọc (Passed screening) | ok |
| layers 2–3 in progress | Đang xác minh biến động (Verifying land-cover change) | warn |
| NOT_PASS | Chưa đạt sàng lọc EUDR (Not passing EUDR screening) | fail |
| INCONCLUSIVE / INSUFFICIENT_DATA | Chưa đủ dữ liệu (Insufficient data) | neutral |

## 7. Formatting

| Kind | Correct | Wrong |
|---|---|---|
| Money | `1.426.800.000 ₫` | `1,43 tỷ`, `1426800000 VND` |
| Unit price | `118.900 ₫/kg` | `118,9k` |
| Quantity | `12.000 kg` | `12 tấn` (unless the spec allows) |
| Percentage | `12,5 %` | `12.5%` |
| Date | `02/12/2026` | `2026-12-02` |
| Deadline | `17:00 thứ Tư 02/12 (giờ VN)` | `2026-12-02T10:00Z` |
| Time left | `còn 22 giờ`, `còn 2 ngày` | `22h` |

Display time zone is always `Asia/Ho_Chi_Minh` (helpers in `shared/lib/vietnam-time.ts`). The API returns UTC.

## 8. Icons and images

- One icon set (rule S-03). Size 18/20/24, colour follows the adjacent text.
- No emoji, no generic stock illustrations. Product photos are seller uploads; without one, show a `#E7E3D8` box with a coffee-bean icon.
- Plot maps: background `#DDE6DA`, boundary `brand`, suspected-change area orange `#E58A2B` at 40 %.

## 9. Motion

Motion explains where something came from; it never makes people wait. 200–320 ms, `ease-out`, opacity, scale or height only.

| What | How |
|---|---|
| Menu, select, tooltip | `POPUP_MOTION` from `shared/lib/motion.ts` |
| Menu groups, phone "Menu" | Base UI `Collapsible` + `COLLAPSE_MOTION`; the arrow turns 180° |
| `<details>` | Global CSS, nothing to add |
| `Modal`, `Drawer`, `BottomSheet`, `Toast` | Built into the component |
| Tabs | `TabsUnderline` slides its line; wrap the panel in `<div key={tab} className="animate-page-in">` |
| Page content | `animate-page-in` on the shell's `<main>`, nothing to add |
| Loading | `Skeleton` shimmer |

- Do not animate money, status or error messages.
- `prefers-reduced-motion` turns everything off globally in `index.css`; do not add per-component handling.
