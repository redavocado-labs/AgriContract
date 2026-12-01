# Visual Regression Harness (`tests/qa/visual/`)

Shared Playwright visual-regression utilities introduced in **G2** (`docs/fe/rewrite-plan.md`).

- Viewports checked: **390 × 844**, **768 × 1024**, **1440 × 900** (rule `M-09`).
- Animations/transitions disabled and web fonts awaited before capture.
- One `<screen>.visual.pw.ts` file per rewritten page is added in **G4**; baselines are committed after product owner review and enforced in CI in **G5**.
- Run against mock data (`VITE_MOCK_API=bf04`) via `npm run test:e2e`.
