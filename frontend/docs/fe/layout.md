# layout.md — Grid, breakpoints and alignment

Goal: **every screen aligned, no block falling onto its own line by accident.** Layout is decided by breakpoint and CSS grid, never guessed by `flex-wrap` (rule L-01).

## 1. Breakpoints (Tailwind defaults)

| Name | Width | Device | Notes |
|---|---|---|---|
| base | < 640 px | Phone | One column. Menu becomes a "Menu" button. Primary button full width. |
| `sm`/`md` | 640–1023 px | Tablet, narrow laptop | One content column, max 720. Menu still collapsed. |
| `lg` | ≥ 1024 px | Desktop | Left menu 264 px; content in 2 columns (main + side 340). |
| `xl` | ≥ 1280 px | Wide | Same as `lg`; containers do not grow. |

In these docs "`sm`" in a table header means **phone width (390 px)**. Mandatory checks at 390, 768, 1440 px (rule M-09).

## 2. Page shells

### Public pages (`/`, `/listings`, `/listings/:id`, `/prices`) — `PublicShell`

```
┌──────────────── SiteHeader (white, full width) ─────────────────────┐
│ container: max-w-(--container-public) = 1280, px-6 (phone: px-4)    │
└──────────────────────────────────────────────────────────────────────┘
container: same width, pt-8 pb-16 (phone: pt-5 pb-12), gap-6
```

- Marketplace: `grid gap-6 lg:grid-cols-[288px_minmax(0,1fr)]` (filters | results); one column below `lg`.
- Listing detail: `TwoColumn asideWidth={384}` (content | quote); one column below `lg`, quote moves to the **end**, with a price summary card + "Báo giá" (Quote) button at the top that scrolls down to it.

### App pages (`/workspace`, `/contracts/**`, `/seller/**`, `/operations/**`, …) — `AppShell`

```
lg:    grid-cols-[264px_minmax(0,1fr)]
       [AppSidebar] [main: p-8 pb-16 → container max-w-(--container-app) = 1160, mx-auto]
phone: one column: [AppSidebar collapsed] / [main: px-4 pt-5 pb-12]
```

Inside `main`, blocks stack vertically with `gap-6`, always in this order:

1. `PageHeader` (breadcrumb, status badges, title, subtitle, one primary button)
2. `NextStep` (if something is waiting on the viewer)
3. Tab bar (if the detail page has child routes)
4. Content grid: `<TwoColumn>` = `grid gap-6 lg:grid-cols-[minmax(0,1fr)_340px]`; one column below `lg`.

Every app page uses `<AppShell>` (`shared/layout`); every public page uses `<PublicShell>`. Never write `max-w-[…]` or `mx-auto` inside a page.

## 3. Cards

```
┌ border border-border, rounded-lg (14), overflow-hidden, bg-surface ┐
│ header: px-5 py-4 · grid grid-cols-[minmax(0,1fr)_auto]            │
│   h2 text-h2 (18/24 700)                  secondary link 14 600    │
├ border-b border-border-soft (omit if a list of rows follows)       ┤
│ body: p-5  — OR — a list of rows, each px-5 py-4                    │
└────────────────────────────────────────────────────────────────────┘
```

- Rows inside a card have `border-t border-border-soft` and no gap between rows.
- "Label: value" rows: `grid grid-cols-[minmax(0,1fr)_auto]`, `py-3`, divider `border-b`. One column on phones (rule L-05).
- Never nest a card inside a card. For small groups inside a card use a `bg-surface-subtle` box with `rounded-md`.

## 4. Inner grids

| Case | `lg` | phone |
|---|---|---|
| Quality specs (4 cells) | `grid-cols-4` | `grid-cols-2` |
| Stat tiles (`StatTile`) | up to 4 | up to 2; ≥ 3 → "label: value" list (M-01) |
| Milestone count (buttons 1–4) | `grid-cols-4` | `grid-cols-4`, digits only |
| Product images | `grid-cols-[2fr_1fr]` (cover + column of 2) | one cover image, 200 tall |
| Milestone progress | `Stepper` horizontal | `Stepper` vertical |
| Operations queue tiles | `grid-cols-4` | `grid-cols-2` |

## 5. List rows (fixed columns, never content-sized)

| Component | `lg` | phone |
|---|---|---|
| `ActionRow` | `grid-cols-[40px_minmax(0,1fr)_168px]` | `grid-cols-[40px_minmax(0,1fr)]`, button on the next row, `col-span-full w-full` |
| `PlotRow` | `grid-cols-[minmax(0,1fr)_auto_20px]` | one column, badges under the name |
| `ListingCard` | `grid-cols-[112px_minmax(0,1fr)_232px]` | `grid-cols-[72px_minmax(0,1fr)]`, price and buttons below, full width |
| `NextStep` | `grid-cols-[24px_minmax(0,1fr)_auto]` | `grid-cols-[24px_minmax(0,1fr)]`, button below, full width |

## 6. Bugs we have already hit, and the fix

| Bug | Cause | Correct approach |
|---|---|---|
| Blocks misaligned, edges don't line up | `flex-wrap` with differing `flex-basis`; each block decides its own width | Fixed-column grid per breakpoint |
| "92/100" broke into "92/10 0" | Three stat tiles side by side on a phone | Max 2 tiles; numbers `nowrap` |
| A block falls onto its own line, looking stranded | Title + 2 badges + price + button crammed in one row | Phone row: 1 text block + 1 action |
| Tiny button in the middle of a row | Button shrinks to its text after wrapping; `Button` default is `h-8` (32 px) | `h-11` default, `h-12` primary; full width on phones |
| "giữ12.000kg" lost its spaces | Literal text and variables as direct children of `display:flex` | Build the string first, wrap in a `<span>` (M-10) |
| Header and content edges don't match | 9 container widths in code (`1160`, `1440`, `1200`, `1000`, `900`, `820`, `720`, `680`, `520`) | Only `--container-app 1160`, `--container-public 1280`, `--container-form 720` |
| Side column differs per page | `340px`, `320px`, `2fr/1fr`, `1.15fr/1fr`… | Only `TwoColumn` with 340 (or 384 for listing detail) |
