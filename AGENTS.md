# AGENTS.md — AgriContract frontend

Codex and Antigravity read this file automatically in every session in this repo. Keep one copy at the repo root **and** one in `frontend/`. Details live in `frontend/docs/fe/`; this file only says what to read, in what order, and which commands to run.

Stack: React 19 · TypeScript 6 · Vite 8 · Tailwind 4 (`@theme` in `src/index.css`) · shadcn base-nova + `@base-ui/react` · React Router 7 · TanStack Query 5 · react-hook-form + zod · Keycloak · Vitest + MSW · Playwright + axe · oxlint.

Product language is **Vietnamese**. All user-facing copy is Vietnamese; code, comments, commit messages and PR descriptions are English.

## 0. A rewrite is in progress

The repo is being standardised following `docs/fe/rewrite-plan.md`. Before any task, open that file and check the status table. Do **not** change a page the old way if the foundation phases (G1–G3) it depends on are not done.

## 1. Read before writing any UI code (in this order)

1. `docs/fe/rules.md`: hard rules, each with an ID to cite in review.
2. `docs/fe/spec.md`: the section for the screen you are building. No section → **stop and ask**.
3. `docs/fe/components.md`: target components, file names, props. Never create a duplicate.
4. `docs/fe/layout.md` + `docs/fe/style.md`: page shells, allowed Tailwind classes, tokens.
5. `docs/fe/ia.md`: routes and `operationId`s. Only call APIs that exist in `contracts/openapi/golden-flow-api.yaml` and `contracts/events/supplementary-services-api.yaml`.

Step-by-step procedures live in `.agents/workflows/`: `new-page.md`, `new-component.md`, `review-ui.md` (Antigravity runs them as `/new-page` etc.; Codex opens the file and follows it).

## 2. Structure and boundaries

```
src/
  shared/ui/        primitives and composed blocks, no domain knowledge
  shared/layout/    AppShell, PublicShell, TwoColumn (phase G2)
  shared/lib/       money, number, Vietnam-time formatting
  shared/api/       client, errors, Idempotency-Key
  features/<x>/     api/ hooks/ components/ lib/ + index.ts (public surface)
  routes/           one file = one page, composition only; route layouts in routes/layouts/
```

- `shared` never imports from `features` or `routes`.
- A feature imports another feature **only through its `index.ts`**, and the dependency must be declared in `featureDependencies` in `scripts/check-architecture.mjs`. Adding a dependency means editing the script in the same PR and explaining why.
- A file in `src/routes/` exports exactly one page component. No child components defined there (rule R-06).

## 3. Commands (run in `frontend/`; all must pass before you report "done")

```bash
npm ci
npm run typecheck
npm run lint
npm run check:architecture
npm run check:tokens        # added in phase G0, see rewrite-plan.md
npm run check:contracts
npm test
npm run test:e2e            # when changing a flow covered in tests/qa
```

View components in isolation: `npm run dev`, then open `/components` (desktop) and `/components/mobile` (390 px). Every new component or variant must appear there.

Mock data: `VITE_MOCK_API=bf04` (DEV only, lives in `src/mocks/`). For `planned` APIs, add an MSW handler; never hard-code fake data inside components.

## 4. The five most important rules (full list in `rules.md`)

1. **Reuse first, create second.** If a second block looks like an existing one, add a prop to the existing component. Never copy.
2. **One page, one job.** Contract overview, one milestone, one plot are separate routes. Do not pile several forms and many cards onto one page.
3. **Fixed grids.** Page layout uses `AppShell` / `PublicShell` + `TwoColumn`. Never use `flex-wrap` to split main and side columns.
4. **Phones:** at most 2 tiles side by side; numbers and money never wrap; the primary button is full width; text containing variables is built as one string first.
5. **Tokens, not magic numbers.** No hex, no `text-[13px]`, no `rounded-[9px]`, no `max-w-[…]` other than the 3 allowed containers.

## 5. When unsure

- Spec unclear → write it under "Open questions" in the PR. Do not guess.
- API not yet in the yaml (RFQ, buyer–seller messaging, organisation membership, three-layer EUDR) → do not invent endpoints. Use an MSW handler tagged `TODO(api): <capability>`.
- Want to change a rule → open a separate PR that edits `docs/fe/` first.

## Code Review Rules

- Reject PRs that hard-code hex colours, font sizes, radii or widths instead of tokens.
- Reject PRs that define child components inside `src/routes/*.tsx`.
- Reject PRs that create a component with the same shape as one listed in `docs/fe/components.md`.
- Reject PRs that use `flex-wrap` for page column layout.
- Reject PRs that compute action permissions inside components instead of `features/<x>/lib/available-actions.ts`.
- Require screenshots at 390, 768 and 1440 px for every UI change.
