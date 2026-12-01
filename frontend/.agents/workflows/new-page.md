---
description: Build or rewrite a page to spec, composed from shared components
---

# /new-page

Input: a screen name or spec ID (e.g. `S-05`).

0. Open `docs/fe/rewrite-plan.md` and check that G1–G3 are done for every component this page needs. If not, **stop** and report which items are missing.
1. Open `docs/fe/spec.md` and find the section. If there is none, **stop** and reply: "No spec for this screen yet; section S-xx must be written first." Do not design it yourself.
2. Open the design artboards linked in the section (`#artboard-<Name>` and `#artboard-<Name>Phone`). If you cannot open them, rely on the section's tables, which are complete on their own.
3. Read `docs/fe/rules.md` (all of it) and `docs/fe/layout.md` §2 (page shells).
4. Build the **Block → component** table from the spec. For each block, look in `docs/fe/components.md`:
   - Exists → write its name.
   - Close → write "add prop `<name>` to `<Component>`".
   - Missing → write "NEW" with a reason and the second place that will use it. If there is no second place, keep it in `features/<domain>/components`, not `shared`.
5. List the APIs per `docs/fe/ia.md`, marking live / planned / not coded / no API. For planned or missing APIs, add MSW handlers tagged `TODO(api): <name>`.
6. Write the **Plan** using the template in `docs/fe/process.md` §4. Antigravity: present it as the Implementation Plan and wait for approval before editing files. Codex: print the plan first and wait for approval.
7. For every component marked NEW or needing a prop: run `/new-component` first.
8. Create or rewrite the page in `src/routes/<name>-page.tsx`; register new routes in `src/App.tsx` (lazy):
   - Use `PublicShell` or `AppShell`, then `TwoColumn` if there is a side column (`src/shared/layout`).
   - The route file contains one component only; child blocks live in `src/features/<domain>/components`.
   - Action permissions come from `src/features/<domain>/lib/available-actions.ts`.
   - Data comes from existing hooks in `features/<domain>/hooks`.
   - Block order exactly as in the spec, for `lg` and phones.
   - No hex, no arbitrary Tailwind values, no `flex-wrap` for columns.
   - All 4 states: loading, empty, error, data.
9. Run `/review-ui`.
10. Open the PR with `.github/pull_request_template.md`, including screenshots at 390 / 768 / 1440 px next to the artboards.
