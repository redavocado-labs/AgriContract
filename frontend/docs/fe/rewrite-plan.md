# rewrite-plan.md — Plan to rewrite the frontend properly

## Principles

- **Rewrite in layers, in this repo.** No new repo, no wipe-and-restart. Keep the API client, hooks, schemas, mocks, tests and architecture script: those are the healthy parts (`audit.md` §1).
- **Bottom up:** tokens → page shells → shared components → pages. A page is only rewritten once every component it needs is done.
- **One rewritten page = one PR**, following its `spec.md` section. Existing tests for the page must still pass. If a test breaks because the DOM changed, rewrite the test against behaviour; never delete it.
- **No mixing:** foundation PRs do not touch pages; page PRs do not touch `shared` (except adding one prop with a test).
- The status table at the end of this file is the only place progress is recorded. Agents read it before starting.

## G0 — Clean up and guard (½ day)

| Task | Done when |
|---|---|
| `.gitignore` adds `.env`, `.env.*`, keeps `!.env.example` | `git status` does not show `.env` |
| Copy `scripts/check-tokens.mjs` (shipped with these docs) into `frontend/scripts/`, add `"check:tokens": "node scripts/check-tokens.mjs"` to `package.json` | `npm run check:tokens` prints ~441 violations (baseline in `audit.md` §4) |
| Add `docs/fe/`, `AGENTS.md`, `.agents/workflows/`, `.github/pull_request_template.md` | Agents can read them; new PRs use the template |

## G1 — Tokens matching the design (1 day)

| Task | Done when |
|---|---|
| Change colour **values** in `src/index.css` per `style.md` §2 (keep variable names) | `/components` shows the new palette |
| Add `--color-locked*` and a `locked` variant to `StatusBadge` and `Banner` | Visible in the showcase |
| Add type scale `--text-display`, `--text-h1`, `--text-h2`, `--text-h3`, `--text-body`, `--text-body-sm`, `--text-meta`, `--text-caption`, `--text-micro`, `--text-money`, `--text-money-lg` (`style.md` §3) | `text-caption` etc. usable in Tailwind |
| Radii: `--radius-sm 8`, `--radius-md 10`, `--radius-lg 14`, `--radius-full` | `rounded-lg` on cards = 14 |
| Containers: `--container-app 1160px`, `--container-public 1280px`, `--container-form 720px` | `max-w-(--container-app)` usable |
| `Button`: `default` h-11, `lg` h-12, `sm` h-9, drop `xs`, `icon` size-11, add `fullWidth` | No button under 44 px outside desktop tables |

Prompt for the agent:
> Do G1 in `docs/fe/rewrite-plan.md`. Only edit `src/index.css`, `src/shared/ui/status-badge.tsx`, `src/shared/ui/banner.tsx`, `src/shared/ui/button.tsx` and the showcase. Do not touch pages. Run the commands in `AGENTS.md` §3. Attach before/after screenshots of `/components`.

## G2 — Page shells (1–2 days)

| Task | Done when |
|---|---|
| `src/shared/layout/app-shell.tsx`: grid `264px 1fr` at `lg`, collapsed menu below `lg`, main `max-w-(--container-app)` | In the showcase at 390 and 1440 |
| `src/shared/layout/public-shell.tsx`: `SiteHeader` + container 1280 + `Footer` | Same |
| `src/shared/layout/two-column.tsx`: `lg:grid-cols-[minmax(0,1fr)_340px]`, props `aside`, `asideWidth: 340 \| 384`, `asideFirstOnMobile` | Same |
| `src/routes/layouts/app-nav.ts`: menu items per role (moved out of `ContractsLayout`) | `AppShell` takes `items` from here |
| Move the 19 routes off `ContractsLayout` onto `AppShell` (swap imports, no content changes) | `ContractsLayout` deleted, all tests pass |
| Delete `shared/ui/page-layout.tsx` | No imports left |
| Visual-regression harness `tests/qa/visual/`: Playwright `toHaveScreenshot()` at 390 / 768 / 1440 with mock data (`VITE_MOCK_API`), fonts loaded, animations off; one spec file per page | `npm run test:e2e` runs it; no baselines yet |

## G3 — Target shared components (3–4 days)

Per the "Target" tables in `components.md` §2. Order:

1. `PageHeader` (new), `ErrorState` (new, replaces the two `Failure` functions), `StatTile` (renamed from `metric-card`, value `nowrap`).
2. `ActionRow` (new), `KeyValueList` (change: `stackOnNarrow` on by default at `sm`, value `nowrap`).
3. `NextStep` (a `Banner` variant with a button; button drops below and goes full width at `sm`).
4. `Stepper` merging `stepper` + `vertical-stepper` (`orientation` switches by breakpoint).
5. `Deadline` merging `deadline-pill` + `countdown`.
6. `AppTopBar` and `SiteHeader` replacing `top-bar`, `mobile-top-bar`, `mobile-header`, `public-mobile-nav`, `routes/layouts/public-nav`.
7. `features/listings/components/listing-card.tsx`, `quote-panel.tsx`, `filter-panel.tsx`, `price-strip.tsx`; `features/plots/components/plot-row.tsx`.

Each component: one PR, present in `/components` and `/components/mobile`, with a test of its main behaviour.

## G4 — Rewrite pages per spec (0.5–1.5 days each)

Order follows the golden flow (what users hit first goes first):

| # | Current route | Spec | Notes |
|---|---|---|---|
| 1 | `/listing` | S-01 | Rename to `/listings` (keep `/listing` as a redirect) |
| 2 | `/listings/:id` | S-02 | Move `OfferAction`, `ListingPlots`, `ListingDetails` into `features/listings` |
| 3 | `/contracts/new` | S-02 (quote panel) | `create-contract-page` (382 lines) → uses `QuotePanel` |
| 4 | `/workspace` | S-03 To-do | Currently points at `AccountPage`; build the new page |
| 5 | `/contracts` | contract list | `ActionRow` instead of a table |
| 6 | `/contracts/:id` | S-04 | Overview only; termination and replacement panels move to child routes |
| 7 | `/contracts/:id/milestones/:milestoneId` | S-05 | Split `party-actions.tsx` by step; one form per page |
| 8 | `/seller/plots`, `/seller/plots/:id` | S-06, S-07 | Split the 511-line workbench into list + single-plot page |
| 9 | `/seller/listings` | spec needed | 656-line workbench |
| 10 | `/operations/*` | S-08 + one spec per queue | Add `/operations` overview |
| 11 | `/disputes/*`, `/inspections/*`, `/admin/*` | spec needed | |
| 12 | `/`, `/prices`, `/escrow`, `/how-it-works`, `/reputation/:userId` | public pages | Remove hex, use `PublicShell` |

Prompt for the agent (change the numbers):
> Run `/new-page` for spec S-05 (route `/contracts/:id/milestones/:milestoneId`). Keep the existing hooks and api in `features/milestones`. Produce the block → component table first and wait for approval. Do not edit `shared/` in this PR.

## G5 — Tighten the rules (½ day, after G4 item 8)

| Task | Done when |
|---|---|
| Switch `check:tokens` to `node scripts/check-tokens.mjs --strict` | CI fails on hex, arbitrary values or child components in routes |
| Delete showcase-only components that no spec uses | `audit.md` §2 P2 list is empty |
| Visual baselines + axe for every rewritten page run in CI | A pixel change to an approved page fails CI unless the baseline update is approved |

## Definition of done for a rewritten page

- [ ] Block order matches the spec at `lg` and `sm`.
- [ ] No child components in the route file; no hex or arbitrary values (`check:tokens` clean for that file).
- [ ] Action permissions come from `features/<x>/lib/available-actions.ts`.
- [ ] All 4 states (loading, empty, error, data).
- [ ] Existing tests pass; new behaviour has tests.
- [ ] Screenshots at 390 / 768 / 1440 in the PR, compared side by side with the design canvas.
- [ ] After the product owner approves the screenshots, the visual baseline for this page is committed in `tests/qa/visual/` (`process.md` §7).

## Status table (update in every PR)

| Phase / item | Status | PR |
|---|---|---|
| G0 | done | feat/fe-redesign |
| G1 | done | feat/fe-redesign |
| G2 | done | feat/fe-redesign |
| G3.1 PageHeader, ErrorState, StatTile | done | feat/fe-redesign |
| G3.2 ActionRow, KeyValueList | done | feat/fe-redesign |
| G3.3 NextStep | done | feat/fe-redesign |
| G3.4 Stepper | done | feat/fe-redesign |
| G3.5 Deadline | done | feat/fe-redesign |
| G3.6 AppTopBar, SiteHeader | done | feat/fe-redesign |
| G3.7 listings, plots components | done | feat/fe-redesign |
| G4.1 – G4.12 | done | feat/fe-redesign |
| G5 | done | feat/fe-redesign |
