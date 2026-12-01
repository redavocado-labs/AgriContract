# rules.md — Hard rules for the AgriContract frontend

Every rule has an ID to cite in review ("violates M-01"). **MUST** is mandatory. **MUST NOT** is forbidden. To change a rule, edit this file in a separate PR.

## A. Reuse and structure

- **R-01** MUST check `components.md` before writing any UI block. If a component exists, use it, even if it only looks "close": add a prop instead of creating a copy.
- **R-02** MUST NOT create a page-only component that repeats the shape of an existing one (card, list row, status badge, stat tile, notice banner…).
- **R-03** A new shared component is only created when at least 2 pages need it, or the spec says so. Follow `process.md` §3 and add it to `components.md` in the same PR.
- **R-04** Pages only compose components and fetch data. Formatting of money, dates and statuses lives in shared helpers (`shared/lib`, `features/<x>/lib`), never re-implemented in a page.
- **R-05** MUST NOT copy-paste JSX between two pages. The second occurrence is the moment to extract a component.
- **R-06** A file in `src/routes/` exports exactly **one** page component and only composes. MUST NOT define child components inside a route file (current violations: `marketplace-page`, `listing-detail-page`, `create-contract-page`, `milestone-page`, `disputes-page`, `plot-reviews-page`, `remedy-retry-page`).
- **R-07** "What can the viewer do" for each domain lives in **one** function, `features/<x>/lib/available-actions.ts`. Components only read its result; they never compare `status`, `role`, `holderRole`… themselves. When the backend ships `availableActions`, only that function's body changes.
- **R-08** A component over 300 lines MUST be split before new features are added to it.
- **R-09** Page shells come only from `AppShell` / `PublicShell` / `TwoColumn` in `shared/layout`. MUST NOT keep a shared shell inside a feature (as `ContractsLayout` does today).

## B. Layout and alignment

- **L-01** Page-level layout MUST use CSS grid with a fixed column count per breakpoint (`layout.md` §2). MUST NOT use `flex-wrap` with differing `flex-basis` to split main/side columns: that is what makes blocks misalign.
- **L-02** Every block on a page shares the container's left and right edges. No block adds its own horizontal margin or `max-width`.
- **L-03** Spacing uses only the scale `4, 8, 12, 16, 20, 24, 32, 48, 64` px (Tailwind `1, 2, 3, 4, 5, 6, 8, 12, 16`). The gap between major page blocks is always `24` (`gap-6`).
- **L-04** Card header: padding `16px 20px`, title 18/24 weight 700, secondary link right-aligned on the same row. Card body padding `20px`. List rows inside a card: padding `16px 20px`.
- **L-05** "Label: value" rows use grid `minmax(0,1fr) auto` (value right-aligned) on desktop; on phones they become one column (value under label, left-aligned).
- **L-06** The side column is always `340px` (app pages) or `384px` (listing detail). No other widths.

## C. Responsive (learned from real bugs)

- **M-01** On phones (< 640 px) MUST NOT place more than **2** tiles side by side. Three or more stats become a vertical "label: value" list (L-05). *(Original bug: three tiles Reputation / Completed / Breaches broke "92/100" into "92/10 0".)*
- **M-02** Money, quantities, scores, dates/times and contract codes MUST NOT wrap mid-value: use `whitespace-nowrap`. If there is no room, change the layout (M-01); do not shrink the text.
- **M-03** Do not cram a row. On phones a row holds at most 1 text block + 1 action, or 1 label + 1 value. Status badges go on the line under the title, not beside it.
- **M-04** On phones the primary action button MUST span the full width of its container (`w-full`, height ≥ 48 px). MUST NOT let it shrink to its text. On desktop, buttons inside list rows are a fixed `168px` wide.
- **M-05** Two-column layouts (main + side) collapse to one column below 1024 px. The phone order is set by the spec; default: page header → "your turn" banner → main content → side column.
- **M-06** The left menu collapses into a "Menu" button below 1024 px. Filters collapse into an open/close block (`<details>` or `BottomSheet`), closed by default below 640 px.
- **M-07** Multi-column tables are not used on phones. Use list rows (`ActionRow`, `PlotRow`…) at every size. Tables (`DataTable`) are only used in `/operations`, `/admin`, `/disputes`, inside an `overflow-x-auto` box.
- **M-08** Tab bars and filter chip strips scroll horizontally on phones; they never wrap.
- **M-09** Every UI PR MUST include screenshots at **390, 768 and 1440 px**.
- **M-10** Button labels and strings containing variables (e.g. "Gửi đề nghị · giữ 12.000 kg") MUST be built into **one string** by a formatter and placed in a single `<span>` inside the button. MUST NOT put literal text and `{variables}` as direct children of a `display: flex`/`grid` element. *(Original bug: the button showed "giữ12.000kg" because the whitespace between fragments was swallowed.)*
- **M-11** The label side of a "label: value" row MUST be short (≤ 24 characters) so it never pushes the value onto a new line on phones. Long explanations go in a separate caption line below.

## D. Pages and information

- **P-01** One page does one main job. A page with **more than one form** or **more than three content cards** in its main column must be split (see `ux.md` §3).
- **P-02** Detail pages with several facets use tabs where **each tab is a child route**, not tabs that show/hide content within one page.
- **P-03** Secondary or dangerous actions (terminate, replace contract, report breach) live in the "Thêm" (More) menu in the page header, not as a list of buttons on the page.
- **P-04** Each page has exactly **one** primary button. Others are secondary (outline) or links.

## E. Data and state

- **D-01** Only call APIs with an `operationId` in the two yaml files. Missing → MSW handler tagged `TODO(api)` and a note in the PR.
- **D-02** Action buttons only appear when allowed by `available-actions.ts` (R-07), which will later read `availableActions` from the API. The "your turn" banner reads `nextStep`. Never infer from `status` inside a component.
- **D-03** Every write sends an `Idempotency-Key` header (a UUID created once per user click, reused on retry).
- **D-04** Every page MUST have all 4 states: loading (skeleton), empty (one explanatory sentence + one action), error (human-readable message + retry), data.
- **D-05** On 409 (state changed), refetch and show "Thông tin vừa thay đổi, đã cập nhật" ("Information just changed, refreshed"). MUST NOT auto-retry writes.
- **D-06** Fields marked `x-implementation: planned` render only when the API returns them; the UI MUST work when they are absent.

## F. Style

- **S-01** Colours, font sizes, radii and shadows come only from tokens in `style.md`. MUST NOT write hex values in components.
- **S-02** Status colours are used only via `StatusBadge` / `Banner` tones: action (info), ok (success), locked, warn (warning), fail (danger), neutral. Red (`danger`) is only for real failures, never decoration.
- **S-03** No emoji as icons. Use **one** icon set across the app (currently Material Symbols; `components.json` declares `lucide` and must be corrected to match).
- **S-04** Tailwind: MUST NOT use arbitrary values for things that have tokens: `text-[13px]`, `rounded-[9px]`, `p-[18px]`, `max-w-[820px]`, `bg-[#…]`. Use `text-caption`, `rounded-md`, `p-5`, `max-w-(--container-app)`, `bg-surface`. `npm run check:tokens` reports these patterns.
- **S-05** Only `rounded-sm` (8), `rounded-md` (10), `rounded-lg` (14), `rounded-full`. No `rounded-xl`, `rounded-2xl`.

## G. Accessibility

- **A-01** Buttons are `<button>`, links are `<a>`/`<Link>`. No `onClick` on `div` or `span`.
- **A-02** Minimum touch target 44 × 44 px. `Button` default MUST be `h-11`; `size="sm"` (`h-9`) is only allowed inside desktop tables.
- **A-03** Text contrast ≥ 4.5:1. Secondary text uses `text-text-secondary` (#3F4540) or `text-text-muted` (#4A504B) on white; nothing lighter.
- **A-04** Every input has a `<label>`. Icon-only buttons have `aria-label`.
- **A-05** Status is never conveyed by colour alone: `StatusBadge` always has text.

## H. Vietnamese copy

All user-facing text is Vietnamese. These rules govern how it is written:

- **C-01** Money in full: `1.250.000.000 ₫`. Never `1,25 tỷ`. Unit price `118.900 ₫/kg`.
- **C-02** Dates `dd/mm/yyyy`; deadlines include time and "(giờ VN)": `17:00 thứ Tư 02/12 (giờ VN)`.
- **C-03** Quantities `12.000 kg`; percentages `12,5 %` (comma decimal, space before %).
- **C-04** Copy states the action, never an enum code: "Đến lượt bạn cân hàng" ("Your turn to weigh the goods"), not "WEIGH". The enum → copy mapping is in `style.md` §6.
- **C-05** Proper names with an apostrophe (H’Hen, M’gar) use ’ (U+2019) inside code strings to avoid quoting bugs.
- **C-06** MUST NOT show technical names to users: operationId, service names, enums, "x-implementation", "mock". Developer notes go in code or the PR, never on screen.
