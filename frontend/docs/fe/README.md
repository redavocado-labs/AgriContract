# AgriContract frontend docs

Source of truth for building and maintaining the AgriContract frontend. Humans and agents (Codex, Antigravity) read the same set. All docs are in English; user-facing UI copy quoted inside stays Vietnamese.

## Files

```
<repo>/
  AGENTS.md                         ← copy of frontend/AGENTS.md (kept in sync; Antigravity & Codex read from repo root)
  .github/pull_request_template.md
  frontend/
    AGENTS.md                       ← frontend instructions for tools opened inside frontend/
    .agents/workflows/              ← /new-page, /new-component, /review-ui
    scripts/check-tokens.mjs        ← token / one-off checker (strict mode)
    scripts/sync-material-icons.mjs ← self-hosted Material Symbols woff2 subset sync & check
    docs/fe/
      README.md          ← this file
      rules.md           ← hard rules with IDs to cite in review
      lessons-learned.md ← post-redesign CI, font, a11y, and architecture lessons
      process.md         ← team workflow and how the design is locked in
      spec.md            ← per-screen specs (S-01 … S-09 + template), linked to canvas artboards
      components.md      ← shared and domain components (props, file names)
      layout.md          ← breakpoints, shells, allowed Tailwind classes
      style.md           ← tokens, mapping to src/index.css, enum copy
      ux.md              ← users, principles, when to split pages, where things go
      ia.md              ← routes (per App.tsx) → operationIds and API status
      checklist.md       ← self-review before a PR
```

Antigravity loads root `AGENTS.md` and `GEMINI.md` automatically at session start (root `AGENTS.md` first, then `GEMINI.md`); workflows in `.agents/workflows/` run as `/name`. Codex concatenates `AGENTS.md` files from the repo root down to the working directory; the closer file wins.

## Index by Priority

### Tier 1 — Always read first
- `rules.md` — hard rules with IDs (`R-*`, `L-*`, `M-*`, `P-*`, `D-*`, `S-*`, `A-*`, `C-*`).
- `lessons-learned.md` — CI, self-hosted Material Symbols `.woff2` subset, offline Playwright, a11y, and bundle pitfalls.

### Tier 2 — Consult when building/updating a screen or component
- `spec.md` — per-screen specs (`S-01`…`S-09`, desktop/mobile block order, canvas links).
- `components.md` — shared and domain components (file names, props; reuse first).
- `layout.md` — breakpoints, shells (`AppShell`, `PublicShell`, `TwoColumn`), allowed Tailwind classes.
- `style.md` — design tokens, `src/index.css` mapping, Vietnamese enum copy, formatting rules.
- `ia.md` — routes → `operationId`s and API availability.

### Tier 3 — Context, workflow & PR self-review
- `ux.md` — target users, UX principles, page-splitting criteria.
- `checklist.md` — self-review checklist before opening a PR.
- `process.md` — branching, PR workflow, and design-lock layers.

## Where to start

1. Read Tier 1 (`rules.md` and `lessons-learned.md`).
2. New or updated screen: `/new-page` → `spec.md` → `components.md` → `layout.md` + `style.md` → `ia.md`.
3. Before opening a PR: walk through `checklist.md` and run all commands in `AGENTS.md` §3 (without `.env` and without local user fonts).

## Priority when documents disagree

`rules.md` > `spec.md` > `components.md` / `layout.md` / `style.md` > design canvas > current code > personal habit.

The canvas uses Vietnamese route names and a 1120 px container for illustration; code follows `ia.md` (existing routes) and `layout.md` (1160 px container).

## Sources

- Design: canvas "AgriContract — Thiết kế web" (4 pages: users and design system, sitemap and APIs, main screens, reusable components).
- Redesign baseline: G0–G5 + Waves 1–6 merged in PR #865.
- API: `contracts/openapi/golden-flow-api.yaml`, `contracts/events/supplementary-services-api.yaml`.
