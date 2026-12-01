# audit.md — Review of the current frontend (01/12/2026)

Scan of `frontend/` (zip of 01/12). About 36,000 lines of TS/TSX, 31 routes, 16 features, 72 files in `src/shared/ui`. PHASE-G-HANDOFF reports lint, typecheck, `check:architecture` and `check:contracts` passing, and 258/258 tests passing.

**Verdict:** the foundation is good; **do not rewrite from scratch**. Feature boundaries are enforced by a script, tokens exist in `index.css`, there is a `shared/ui` library, tests and mocks. The problems are in 5 places:

1. Buttons below the 44 px touch target.
2. Page shells are not unified.
3. The palette does not match the new design, and primary equals success.
4. The component library has duplicates and showcase-only entries.
5. Several pages define components inside the route file.

## 0. Security: fix now

- [ ] `.gitignore` does not exclude `.env` (only `*.local`). Add `.env` and `.env.*`, keep `!.env.example`. A `.env` file was included in the shared zip: if it holds real secrets, rotate them.
- [ ] When sharing code, also drop `.stryker-tmp/` (8.3 MB), `coverage/` (4.6 MB), `dist/` (2 MB). They are about 80 % of the zip and are all regenerated.

## 1. What is already right (keep)

| What | Where | Notes |
|---|---|---|
| `routes → features → shared` boundaries | `scripts/check-architecture.mjs` | Features import other features only via `index.ts`, declared in `featureDependencies`. Matches the R-rules. |
| Colour, type, radius tokens | `src/index.css` (`@theme inline`) | Raw Tailwind colours are almost never used (1 place in `footer.tsx`). |
| Base components | `src/shared/ui` (shadcn base-nova + base-ui) | `Button` in 51 places, `Banner` 52, `StatusBadge` 37, `EmptyState` 29, `Skeleton` 30, `KeyValueList` 18. |
| Testing | Vitest, Playwright + axe, Stryker, MSW | `check:contracts` verifies frozen API contracts. |
| Fonts | Be Vietnam Pro + JetBrains Mono | Matches the design. |

## 2. Problems by priority

### P1 — Buttons are too small for fingers

`shared/ui/button.tsx` (stock shadcn sizes): `default` 32 px (`h-8`), `lg` 36 px, `sm` 28 px, `xs` 24 px, `icon` 32 px. Every size is below the 44 px minimum (rule A-02), so buttons look "tiny" and are hard to tap on phones.

**Fix:** `default` → `h-11` (44), `lg` → `h-12` (48, form primary and phones), `sm` → `h-9` (36, **only** in desktop `DataTable`), drop `xs`, `icon` → `size-11`. Add a `fullWidth` prop. One file, affects every page: do it in G1.

### P1 — Page shells are not unified (why screens look "off" against each other)

- `shared/ui/page-layout.tsx` (`PageLayout`) is **not used** outside the showcase.
- The real app shell is `ContractsLayout`, but it lives in `features/contracts/components/` while 19 other routes use it, including operator, admin, arbitrator and inspector pages. A shared shell parked inside one feature.
- Public pages each build their own shell (home, marketplace, listing-detail, prices, escrow, how-it-works, public-reputation).
- Containers use 9 widths: `1160` (14 places), `1440` (4), `820`, `680`, `1200`, `900`, `720`, `520`, `1000`.
- Two-column side widths use 6 patterns: `340px`, `320px`, `1fr/320`, `2fr/1fr`, `1.15fr/1fr`, `190px`.

**Fix:**
- Create `src/shared/layout/` with `AppShell`, `PublicShell`, `TwoColumn`.
- Move the shell part of `ContractsLayout` into `AppShell`. Move the per-role menu list into `src/routes/layouts/app-nav.ts`, because it knows every feature's routes.
- Delete `PageLayout`.
- Use only 3 container widths (`layout.md` §2) and one two-column pattern (`340px`).

### P1 — Primary colour equals success colour

`--color-primary #15803D` and `--color-success #16A34A` are nearly identical, so primary buttons and "passed" badges look the same. The new design separates brand `#1F5A43` from tone `ok #1F6B47`, and adds a `locked` tone for money held in escrow.

**Fix:** change only the **values** in `index.css`, keep variable names (mapping in `style.md` §2). Add `--color-locked`, `--color-locked-tint`, `--color-locked-strong` and a `locked` variant on `StatusBadge`.

### P2 — Duplicate or unused components

30 components in `shared/ui` only appear on `/components` (the showcase):

`avatar, bar-chart-card, bottom-sheet, bottom-tab-bar, breadcrumb, bulk-action-bar, danger-confirm-dialog, date-range-picker, drawer, dropdown-menu, filter-bar, icon-button, line-chart-card, mobile-header, mobile-sticky-cta, mobile-top-bar, money-input, multi-select, negotiation-term-card, notification-item, page-layout, partner-card, progress-bar, public-mobile-nav, repeatable-field-group, reputation-donut, spinner, system-freeze-alert, toggle, verify-chip`

Groups with overlapping purpose to merge:

| Group | Components | Decision |
|---|---|---|
| Top bars | `top-bar`, `mobile-top-bar`, `mobile-header`, `public-mobile-nav`, `public-nav` (routes/layouts) | Two remain: `AppTopBar` (app, with a phone variant) and `SiteHeader` (public). |
| Progress steps | `stepper`, `vertical-stepper`, `milestone-timeline` | One `Stepper` with `orientation` (horizontal at `lg`, vertical on phones). Keep `milestone-timeline` only if it truly differs (per-milestone meta). |
| File upload | `file-upload`, `evidence-uploader` | `EvidenceUploader` uses `FileUpload` internally; docs only allow `EvidenceUploader`. |
| Deadlines | `deadline-pill`, `countdown` | Merge into `Deadline` (label + time left). |
| Page shell | `page-layout`, `ContractsLayout` | → `AppShell` (P1). |
| Stat tile | `metric-card` | Keep, renamed `StatTile` in docs, value gets `nowrap` (rule M-02). |

Showcase-only components: either used within the next sprint (a spec needs them) or deleted. No dead code in `shared`.

### P2 — Components defined inside route files

| Route file | Inline components | Move to |
|---|---|---|
| `marketplace-page.tsx` | `ListingCard` (with a hand-built card shell) | `features/listings/components/listing-card.tsx` (folder is **empty** today) |
| `listing-detail-page.tsx` | `OfferAction`, `ListingPlots`, `ListingDetails` | `features/listings/components/` |
| `create-contract-page.tsx` (382 lines) | `ListingPicker`, `OfferForm`, `OfferEditor` | `features/contracts/components/` |
| `milestone-page.tsx` (494 lines) | `Milestone`, `Summary`, `Action`, `MilestoneFailure` | `features/milestones/components/` |
| `disputes-page.tsx`, `plot-reviews-page.tsx` | `Failure` (identical) | `shared/ui/error-state.tsx` (new) |
| `remedy-retry-page.tsx` | `DepositRetryForm`, `RetryForm` | `features/escrow/components/` (folder is **empty** today) |
| `home-page.tsx` | 7 marketing sections | May stay in the route (static, not reused), but cards and type must use tokens. |

New rule: a file in `src/routes/` exports exactly one page component and only composes (R-06).

### P2 — Oversized files

| File | Lines | Suggestion |
|---|---|---|
| `features/milestones/components/party-actions.tsx` | 801 | Split by step (weigh / receive / confirm / respond). Move "what can be done" into `milestones/lib/available-actions.ts` so it can later be replaced by `availableActions` from the API. |
| `features/milestones/components/force-majeure-panel.tsx` | 742 | Split the claim form from the conclusion view. |
| `features/seller-catalog/components/seller-listings-workbench.tsx` | 656 | Split list and listing form. |
| `features/milestones/components/breach-case-panel.tsx` | 561 | Split by role. |
| `routes/milestone-page.tsx` | 494 | See the table above. |

Threshold: a component over 300 lines is split before new features are added (R-08).

### P2 — Actions computed on the client

No file reads `availableActions` or `nextStep`; both are `planned` on the backend. Show/hide logic for buttons is scattered across panels (e.g. `holderRole`, `terminationRights`, `forceMajeureClaimsLeft`).

**Fix (no need to wait for the backend):** each feature has a single `getAvailableActions(detail, viewer)` in `lib/`, and panels only read its result. When the backend returns `availableActions`, only the body of that function changes.

### P3 — Hand-set type sizes and radii

- Arbitrary font sizes: `text-[13px]` 41×, `text-[22px]` 15, `text-[11px]` 15, `text-[15px]` 14, `text-[18px]` 11, `text-[24px]` 8, `text-[56px]` 6…
- Radii: `rounded-md` 82, `rounded-xl` 26, `rounded-2xl` 9, `rounded-lg` 7, `rounded-[9px]` 5, `rounded-[14px]` 2, `rounded-[30px]` 1, `rounded-[10px]` 1.
- Hex in code: `escrow-page.tsx` (12), `how-it-works-page.tsx` (6), `auth/lib/password.ts` (5), `negotiation-term-card.tsx` (3), `footer.tsx`, `plot-map.tsx`, `reset-success-card.tsx` (2 each).

**Fix:** add the type scale to `@theme` (`--text-caption`, `--text-meta`…) per `style.md` §3 and use `text-caption` instead of `text-[13px]`. Radii only via `rounded-sm/md/lg/full` mapped to tokens. Add `check:tokens` to CI (§4).

### P3 — Icons

`components.json` declares `iconLibrary: lucide`, but the code uses **Material Symbols** (a Google-hosted font loaded with `display=block`) and nothing imports `lucide-react`. Pick one: if keeping Material Symbols, fix `components.json`. An external icon font blocks first render on weak networks; sellers are on 3G, so consider switching to per-icon SVG (lucide).

## 3. Order of work (one PR per line)

1. `.gitignore` adds `.env` (P0).
2. Token values in `index.css`, `locked` variant on `StatusBadge`, `Button` sizes (P1). Screenshot the showcase for approval.
3. `shared/layout/AppShell`, `PublicShell`, `TwoColumn`; move 19 routes off `ContractsLayout`; delete `PageLayout` (P1).
4. `shared/ui/error-state.tsx`; replace the 2 `Failure` functions (P2).
5. `features/listings/components/listing-card.tsx` from marketplace; listing-detail pieces into `features/listings` (P2).
6. Merge top bars, `Stepper`, `Deadline` (P2).
7. Split `party-actions.tsx` and create `milestones/lib/available-actions.ts` (P2).
8. Type scale, `check:tokens`, remove hex (P3).
9. Delete showcase-only components that no spec needs (P3).

From step 3 on, every new or rewritten screen follows `spec.md` and the workflows in `.agents/workflows`. The full plan with phases is `rewrite-plan.md`.

## 4. Token check script `scripts/check-tokens.mjs`

Reports in `src/routes`, `src/features`, `src/shared` (allowed in `src/index.css` and `src/mocks`):

- `#[0-9a-fA-F]{3,6}` in `.tsx`/`.ts`
- `text-[Npx]`, `rounded-xl/2xl/[…]`, `(p|m|gap)-[Npx]`
- raw Tailwind palette colours `(bg|text|border)-(red|green|blue|…)-NNN`
- `max-w-[…]` other than the 3 allowed containers
- `<Button size="xs|sm">` outside tables
- more than one component in a route file (R-06)

Add `"check:tokens": "node scripts/check-tokens.mjs"` to `package.json`. Use `--strict` to exit 1 (phase G5).

### Baseline (run on the 01/12 zip)

| Rule | Violations |
|---|---|
| S-04 arbitrary font size (`text-[13px]`…) | 257 |
| S-01 hex | 53 |
| S-05 radius outside the scale | 40 |
| L-02 arbitrary container width | 34 |
| S-04 arbitrary Tailwind colour | 25 |
| S-04 arbitrary spacing | 18 |
| R-06 child component in a route file | 10 |
| A-02 `size="sm"/"xs"` buttons | 3 (not counting the 32 px default `Button`, fixed in G1) |
| S-04 raw Tailwind palette colour | 1 |
| **Total** | **441 in 90 files** |

Every rewrite PR must lower this number, never raise it. G5 turns on `--strict` once it reaches 0.
