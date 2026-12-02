# Visual Regression Harness (`tests/qa/visual/`)

Shared Playwright visual-regression utilities for frontend pages.

- Viewports checked: **390 × 844**, **768 × 1024**, **1440 × 900** (rule `M-09`).
- Animations/transitions disabled and web fonts awaited before capture.
- Add `<screen>.visual.pw.ts` specs as visual baselines are approved by the product owner.
- Run against mock data (`VITE_MOCK_API=bf04`) via `npm run test:e2e`.
