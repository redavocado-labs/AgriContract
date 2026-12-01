# checklist.md — Self-review before opening a PR

The builder (human or agent) ticks every line before opening a PR. Reviewers use the same list and cite rule IDs when requesting changes.

## Spec and scope
- [ ] The screen has a section in `spec.md`; the PR names it (S-xx) and its `#artboard-…` links.
- [ ] Block order matches the spec at `lg` and on phones.
- [ ] No blocks listed under "Not here" were added.
- [ ] Open questions (if any) are listed in the PR.

## Reuse (R-01 → R-09)
- [ ] Every block uses a component from `components.md`; no component duplicates an existing shape.
- [ ] No JSX copied from another page.
- [ ] New component (if any): ≥ 2 usages, correct folder, present in `/components` and `/components/mobile`, added to `components.md`.
- [ ] Route file defines no child components (R-06); action permissions come from `lib/available-actions.ts` (R-07).
- [ ] No reverse imports (`shared` → `features`, feature → another feature's internals).

## Layout (L-01 → L-06)
- [ ] Page layout uses `AppShell`/`PublicShell` + `TwoColumn`; no `flex-wrap` for columns.
- [ ] All blocks share the container's left and right edges.
- [ ] Spacing uses tokens only; major blocks are `gap-6`.
- [ ] Cards: header `px-5 py-4`, body `p-5`, rows `px-5 py-4`.

## Phone (M-01 → M-11), checked at 390 px
- [ ] No row has more than 2 tiles side by side.
- [ ] No money, quantity or date wraps mid-value.
- [ ] Each row has at most 1 text block + 1 action.
- [ ] Primary button is full width, height ≥ 48.
- [ ] Tabs and filter chips scroll horizontally, never wrap.
- [ ] No multi-column table (except `/operations`, `/admin`, `/disputes`, inside a scroll box).
- [ ] Button labels with variables are one prebuilt string; no lost spaces.
- [ ] No horizontal scrolling of the whole page.

## Data (D-01 → D-06)
- [ ] Only APIs from the yaml; mocks via MSW tagged `TODO(api)`.
- [ ] Action buttons come from `available-actions.ts`; `NextStep` comes from `nextStep`.
- [ ] Writes send `Idempotency-Key`, reused on retry.
- [ ] All 4 states: loading, empty, error, data.
- [ ] Missing `planned` fields do not break the UI.

## Style and copy
- [ ] No hex, arbitrary font sizes, radii or widths (`npm run check:tokens` clean for touched files).
- [ ] Statuses shown via `StatusBadge` with the correct tone.
- [ ] Money, dates, kg, % formatted per `style.md` §7.
- [ ] No technical text on screen (enums, operationIds, services).

## Accessibility
- [ ] Buttons are `<button>`, links are `<a>`/`<Link>`; touch targets ≥ 44 px.
- [ ] Every input has a `<label>`; icon-only buttons have `aria-label`.
- [ ] Keyboard tab order is correct and the focus ring is visible.

## Evidence in the PR
- [ ] Screenshots at 390, 768, 1440 px, next to the canvas artboards.
- [ ] `npm run typecheck`, `lint`, `check:architecture`, `check:tokens`, `check:contracts`, `test` all pass.
- [ ] For pages with an approved visual baseline: visual tests pass, or the baseline update is called out and approved.
