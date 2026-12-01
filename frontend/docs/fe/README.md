# AgriContract frontend docs

These docs are the source of truth for rewriting the frontend **once, properly**. Humans and agents (Codex, Antigravity) read the same set. All of it is in English; user-facing UI copy quoted inside stays Vietnamese.

## Files

```
<repo>/
  AGENTS.md                         ← copy of frontend/AGENTS.md (Codex reads from the repo root down)
  .github/pull_request_template.md
  frontend/
    AGENTS.md                       ← read automatically by Codex and Antigravity, always on
    .agents/workflows/              ← /new-page, /new-component, /review-ui
    scripts/check-tokens.mjs        ← token / one-off checker
    docs/fe/
      README.md        ← this file
      audit.md         ← what is wrong today, with numbers and file names
      rewrite-plan.md  ← phases G0 → G5, agent prompts, status table
      rules.md         ← hard rules with IDs to cite in review
      process.md       ← team workflow and how the design is locked in
      spec.md          ← per-screen specs (S-01 … S-09 + template), linked to canvas artboards
      components.md    ← current → target components (keep / change / merge / new / drop)
      layout.md        ← breakpoints, shells, allowed Tailwind classes
      style.md         ← tokens, mapping to src/index.css, enum copy
      ux.md            ← users, principles, when to split pages, where things go
      ia.md            ← routes (per App.tsx) → operationIds and API status
      checklist.md     ← self-review before a PR
```

Antigravity loads `AGENTS.md`, `GEMINI.md` and `.agents/rules/*.md` from the working directory and its parents up to the repo root; workflows in `.agents/workflows/` run as `/name`. Codex concatenates `AGENTS.md` files from the repo root down to the working directory; the closer file wins.

## Installing into the current repo

1. Unzip at the repo root. You get `AGENTS.md`, `.github/pull_request_template.md` and the `frontend/` additions; nothing existing is overwritten except a previous copy of these files.
2. In `frontend/package.json` add `"check:tokens": "node scripts/check-tokens.mjs"`. Run it once: you should see about 441 violations (the baseline in `audit.md` §4).
3. Fix `.gitignore` (`audit.md` §0).
4. Commit these docs **alone** in one PR (`docs(fe): rules, specs and rewrite plan`), so every later PR is reviewed against them.
5. Make sure the design canvas link in `spec.md` is shared with everyone (and every agent account) that builds UI.
6. Start `rewrite-plan.md` at G1. Give the agent the prompt written there, one phase item per PR.

## Where to start

1. Read `audit.md` (10 minutes) for the current state.
2. Follow `rewrite-plan.md` from G0. Each item is a PR; hand it to an agent with the prompt in that file.
3. New or rewritten screen: `/new-page` → `spec.md` → `components.md`.

## Priority when documents disagree

`rules.md` > `spec.md` > `components.md` / `layout.md` / `style.md` > design canvas > current code > personal habit.

The canvas uses Vietnamese route names and a 1120 px container for illustration; code follows `ia.md` (existing routes) and `layout.md` (1160 px container).

## Sources

- Design: canvas "AgriContract — Thiết kế web" (4 pages: users and design system, sitemap and APIs, main screens, reusable components).
- Code: `frontend/` as of 01/12/2026, PHASE-B … PHASE-G-HANDOFF.
- API: `golden-flow-api.yaml`, `supplementary-services-api.yaml` (PR #830), `API-MOI.md`.
- Business: business decisions of 01/12/2026; code-vs-design report of 10/11/2026.
