# components.md — Shared components: current and target

Read this **before** writing UI (rule R-01). The designs live on page 4 of the canvas (`#artboard-<Component>`). The running versions are at `/components` and `/components/mobile` (`npm run dev`).

## 1. Where things live

```
src/shared/ui/        primitives + composed blocks, no domain knowledge (~70 files today)
src/shared/layout/    AppShell, PublicShell, TwoColumn            (created in G2)
src/features/<x>/components/   components with domain knowledge of <x>
src/features/<x>/lib/available-actions.ts   action permissions for <x>
src/routes/           composition only; one page component per file
```

### The "second time" rule

| Situation | Do |
|---|---|
| Block used by one page only | `features/<domain>/components/`, never inside the route file. |
| A second page needs a similar block | Move it to `shared/ui` (no domain) or keep it in `features/<domain>` (same domain) and **add a prop**. Never copy. |
| Two different features need the same domain block | The owning feature exports it via `index.ts`; declare it in `featureDependencies` in `scripts/check-architecture.mjs`. |
| Two copies already exist | The next PR touching either one must merge them. |

## 2. Target table: what to use

**Keep** = use as is. **Change** = keep the file, adjust per note. **Merge** = replace several files with one. **New** = create in G3. **Drop** = delete unless a spec needs it.

### Primitives (`shared/ui`)

| Target | File | Status | Notes |
|---|---|---|---|
| `Button` | `button.tsx` | **Change** | Variants: `default` (primary), `outline` (secondary), `ghost`/`link`, `destructive`/`destructive-solid`. Drop `secondary` (duplicates `outline`). **Sizes:** `default` h-11 (44), `lg` h-12 (48), `sm` h-9 only in desktop tables, drop `xs`, `icon` size-11. Add `fullWidth`. |
| `IconButton` | `icon-button.tsx` | Keep | `aria-label` required. |
| `TextInput`, `Textarea`, `SelectDropdown`, `Checkbox`, `RadioGroup`, `Toggle` | same names | Keep | `label` required, 16 px text. |
| `MoneyInput` | `money-input.tsx` | Keep | Used in `QuotePanel` and price forms. |
| `OtpInput` | `otp-input.tsx` | Keep | Every OTP signing/confirmation step. |
| `StatusBadge` | `status-badge.tsx` | Change | Add `locked` variant. Tone mapping: action→`info`, ok→`success`, locked→`locked`, warn→`warning`, fail→`danger`, neutral→`neutral`. Drop the `primary` variant (brand colour is not a status). |
| `Banner` | `banner.tsx` | Change | Add `locked`. For notices without an action. |
| `Modal`, `DangerConfirmDialog` | same names | Keep | Confirmations with money consequences use `DangerConfirmDialog`. |
| `DropdownMenu` | `dropdown-menu.tsx` | Keep | The "Thêm" (More) button in `PageHeader`. |
| `Drawer`, `BottomSheet` | same names | Keep both, one per device | `BottomSheet` on phones, `Drawer` on desktop; never hand-roll a sliding panel. |
| `TabsUnderline` | `tabs-underline.tsx` | Change | Support `href` (tabs are child routes), horizontal scroll at `sm`. |
| `SegmentedControl` | same | Keep | 2–4 short choices (e.g. number of milestones). |
| `Pagination` | same | Keep | |
| `Skeleton` | same | Keep | Use the shape that matches the content: `SkeletonCard` (list record), `SkeletonRow` (row inside a card), `SkeletonText`, `SkeletonPanel` (large card). Pass the real height. Plain `Skeleton` is for maps, images and single fields. |
| `EmptyState` | same | Keep | |
| `ErrorState` | `error-state.tsx` | **New** | Replaces the two `Failure` functions in `disputes-page` and `plot-reviews-page`. Props: `error`, `onRetry`. Copy comes from `shared/api/errors.ts`. |
| `Toast` | same | Keep | |
| `Tooltip` | same | Keep | Never put required information in a tooltip. |
| `MoneyDisplay` | `money-display.tsx` | Change | Always `whitespace-nowrap`, format `1.250.000.000 ₫`. |
| `ContentHashDisplay` | same | Keep | |
| `Avatar` | same | Keep | |
| `Spinner` | same | Phase out | Use `Skeleton` for page loading and `Button loading` for buttons. |

### Composed blocks (`shared/ui`)

| Target | Replaces | Status | Props | `sm` behaviour |
|---|---|---|---|---|
| `PageHeader` | the title area of `ContractsLayout` | **New** | `crumbs[]`, `badges[]`, `title`, `subtitle`, `action` (one button), `menu` (DropdownMenu) | Button drops below, full width |
| `NextStep` | `Banner` + hand-placed button | **New** (built on `Banner`) | `tone: action\|warn`, `heading`, `detail`, `cta`, `to` | Button drops below, full width |
| `ActionRow` | `RecordCard` when it represents a task, `QueueListWithPanel` items | **New** | `lead`, `title`, `meta`, `badge`, `tone`, `due`, `dueTone`, `cta`, `ctaVariant`, `to`, `highlight` | `40px 1fr`, button drops below |
| `RecordCard` | — | Keep | Records with a code + several rows (e.g. a breach case) | Rows become one column |
| `StatTile` | `metric-card.tsx` | Change + rename | `label`, `value`, `note`, `tone` | Value `nowrap`; ≥ 3 tiles → use `KeyValueList` |
| `FactGrid` | — | New (#1073) | `items[{label, value, note?, icon?, tone?, wide?}]`, `columns`, `emphasis`, `variant` | Short key facts as tiles: 2 columns on phones, `wide: "phone"` for money. `variant="plain"` inside a card. Long prose → `KeyValueList` |
| `KeyValueList` | — | Change | `items[{label, value, tone?}]`; `stackOnNarrow` **on by default** | One column |
| `Stepper` | `stepper.tsx` + `vertical-stepper.tsx` | **Merge** | `steps[{label, when?}]`, `current`, `orientation: auto\|horizontal\|vertical` | Vertical |
| `MilestoneTimeline` | — | Keep | Milestone list with meta (different from `Stepper`) | |
| `Deadline` | `deadline-pill.tsx` + `countdown.tsx` | **Merge** | `dueAt`, `format: pill\|inline`, `onExpire?` | |
| `EvidenceUploader` | `file-upload.tsx` (used internally) | Keep; `FileUpload` becomes internal | `accept`, `maxBytes`, `value`, scan status | Full width |
| `FilterBar` | — | Keep | Filtered lists in `/operations` | Collapses into a "Lọc" (Filter) button opening `BottomSheet` |
| `DataTable` | — | Keep, **only in `/operations`, `/admin`, `/disputes`** | | Wrapped in `overflow-x-auto` |
| `QueueListWithPanel` | — | Keep | Operator queues with a detail panel | Panel becomes a child page |
| `StickyFormSummary`, `MobileStickyCta` | — | Keep one | Sticky summary + button at the bottom for long forms on phones | |
| `DeltaComparisonBlock`, `NegotiationTermCard` | — | Keep | Comparing terms when editing or replacing a contract. Remove hex from `negotiation-term-card`. | |
| Charts: `LineChartCard`, `BarChartCard`, `HorizontalBarList`, `ReputationDonut` | — | Keep | Only where a spec has a chart | |

### Shells (`shared/layout`, created in G2)

| Target | Replaces | Notes |
|---|---|---|
| `AppShell` | `features/contracts/components/contracts-layout.tsx`, `shared/ui/page-layout.tsx`, `app-sidebar.tsx` (used inside) | Takes `items` from `routes/layouts/app-nav.ts`. Dark menu for internal roles. Phones: `NarrowHeader`. |
| `AppTopBar` | `top-bar.tsx`, `mobile-top-bar.tsx`, `mobile-header.tsx` | One component that adapts per breakpoint. |
| `PublicShell` | hand-built shells in 7 public routes | `SiteHeader` + container 1280 + `Footer`. |
| `SiteHeader` | `routes/layouts/public-nav.tsx`, `public-mobile-nav.tsx` | Below 1024 px: `NarrowHeader`, with account items in `menuSection`. |
| `NarrowHeader` | two separate phone headers in `SiteHeader` and `AppShell` | The only header below 1024 px, on public and app pages: logo, then one "Menu" with the unread count. Account items and "Đăng xuất" go inside the menu, never beside it. |
| `TwoColumn` | scattered `lg:grid-cols-[…]` | `asideWidth: 340 (default) \| 384`, `asideFirstOnMobile`. |
| `BottomTabBar` | — | Only if a spec picks a bottom tab bar for sellers; otherwise Drop. |

### Domain components (`features/<x>/components`)

| Target | Domain | Source | Reuses |
|---|---|---|---|
| `ListingCard` | listings | extracted from `routes/marketplace-page.tsx` | `StatusBadge`, `Button`, `MoneyDisplay` |
| `FilterPanel` | listings | new (per S-01) | `Checkbox`, `TextInput`, `Button` |
| `PriceStrip` | listings | new (from `prices-page`) | — |
| `QuotePanel` | listings | extracted from `create-contract-page` (`OfferForm`, `OfferEditor`) + `OfferAction` | `MoneyInput`, `SegmentedControl`, `KeyValueList`, `NextStep` |
| `ListingPlots`, `ListingDetails` | listings | extracted from `routes/listing-detail-page.tsx` | `PlotRow`, `KeyValueList` |
| `PlotRow` | plots | new | `StatusBadge` |
| `EudrLayers` | plots | new (no API yet) | `StatusBadge`, `KeyValueList` |
| `MilestoneStep*` (`WeighStep`, `ReceiveStep`, `ConfirmOrFlagStep`, `RespondStep`) | milestones | split from `party-actions.tsx` (801 lines) | `EvidenceUploader`, `Button`, `OtpInput` |
| `MilestoneSummary` | milestones | `Summary` extracted from `routes/milestone-page.tsx` | `KeyValueList`, `Stepper` |
| `EscrowSummary` | escrow | new (folder is empty today) | `KeyValueList`, `MoneyDisplay` |
| `RetryDepositForm`, `RetryRemedyForm` | escrow | extracted from `routes/remedy-retry-page.tsx` | |

## 3. Template for a new component

Add a row to §2 and an entry in `/components` (+ `/components/mobile`) with every state:

```md
### <Name>
- File: src/shared/ui/<name>.tsx | src/features/<domain>/components/<name>.tsx
- Used in: <≥ 2 places, or the spec reason>
- Design: #artboard-<Name> (if any)
- Props: ...
- States: default / long text / loading / empty / error / disabled
- sm behaviour (390 px): ...
- A11y: root element, aria-*
- Must not: ...
```
