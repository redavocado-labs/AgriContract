# process.md — How the FE team works

The same process applies to humans and agents (Codex, Antigravity). Goal: every screen is built once, to spec, from shared components, with no rework.

## 1. Lifecycle of a ticket

```
Ticket ─► Read spec ─► Check shared ─► Plan ─► Approve ─► Build missing components ─► Compose page ─► Self-review ─► PR ─► Review ─► Merge
           (spec.md)   (components.md)          (human)    (/new-component)            (/new-page)     (/review-ui)
```

| Step | Input | Output | Done when |
|---|---|---|---|
| 1. Read spec | Ticket, the screen's section in `spec.md`, its canvas artboards | List of blocks, APIs, states | You know which APIs, which actions, and the phone block order |
| 2. Check shared | `components.md` | "Block → component" table | Every block maps to an existing component, or is marked NEW with a reason |
| 3. Plan | 1 + 2 | "Plan" in the PR description (template §4) | A reviewer understands it in one minute |
| 4. **Approve** | Plan | Human says go | **No code before approval** |
| 5. Build missing components | `/new-component` | Component + entry in `/components` and `/components/mobile` + row in `components.md` | All states, works at 390/768/1440 |
| 6. Compose page | `/new-page` | Page in `src/routes/` | No arbitrary styles, no hex, no copies |
| 7. Self-review | `/review-ui` + `checklist.md` | Screenshots at 3 widths, commands pass | Every checklist line ticked |
| 8. Review | PR | Approve or request changes citing rule IDs ("M-01") | No open comments |

For agents, steps 1–3 are **planning**. Antigravity shows its Implementation Plan for approval before editing; Codex must write the plan in its first reply and wait. The person assigning the task approves the plan; only then does the agent write code.

## 2. Roles

| Role | Does |
|---|---|
| Product owner | Writes or approves spec sections. Answers "Open questions". Decides when a rule changes. |
| Component owner (one FE dev) | Reviews every PR touching `shared/`. Keeps `components.md` in sync with code. |
| Screen builder (human or agent) | Follows §1. Does not edit `shared/` in a page PR, except adding a small prop with a test. |
| Reviewer | Uses `checklist.md`. Cites rule IDs when requesting changes. |

## 3. Adding or changing a shared component

1. Re-check `components.md`: can you **add a prop** to an existing component? If yes, do that.
2. If not, write a short proposal in the PR: name, location, at least 2 places that will use it, props, phone behaviour.
3. Build it in `shared/ui` (or `features/<domain>/components`) and add it to `/components` (`src/routes/component-showcase.tsx`) and `/components/mobile` with every state. If a feature now depends on another feature, declare it in `scripts/check-architecture.mjs`.
4. Update `components.md` in the **same PR**.
5. Separate PR from any page PR if the change is bigger than one prop.

## 4. "Plan" template for the PR description

```md
## Screen
<name> · route <...> · spec.md S-xx · design #artboard-<Name>

## Block → component
| Block | Component | New? |
|---|---|---|
| Page header | PageHeader | |
| Your-turn banner | NextStep | |
| Milestone list | ActionRow | |
| Money | KeyValueList | |

## API
- getContract, getContractEscrow (planned → MSW handler TODO(api))

## States
loading / empty / error / data: <how each looks>

## Phone (390 px)
block order: ...

## Open questions
- ...
```

## 5. Branches, commits, PRs

- Branch: `fe/<ticket>-<short-desc>`. During the rewrite: `fe/rewrite-g<n>-<item>` (per `rewrite-plan.md`).
- Commits (English): `feat(contracts): contract overview page`, `fix(listings): full-width quote button on phones`.
- One PR = one screen **or** one `shared` change. Never both.
- A PR includes screenshots at 390 / 768 / 1440 and has run `npm run typecheck && npm run lint && npm run check:architecture && npm run check:tokens && npm test`.

## 6. When spec and design disagree

Priority: `rules.md` > `spec.md` > `components.md` / `layout.md` / `style.md` > design canvas > current code > personal habit. On a conflict, write it under "Open questions" and follow this order until answered. Never silently pick one.

## 7. How the design is locked in (so it does not drift)

Documentation alone does not keep a codebase on design. These layers do:

| Layer | Mechanism | Catches |
|---|---|---|
| Always-on instructions | `AGENTS.md` (read by Codex and Antigravity every session) | Agent forgetting the rules |
| Spec with design links | Every `spec.md` section lists block order + `#artboard-…` links | Agent inventing its own layout |
| Human gate | Plan approval before code (§1 step 4) | Wrong structure before it is built |
| Components only | Pages may only compose components from `components.md`; components are built once to match the canvas (page 4) | Each page restyling things its own way |
| Static checks in CI | `check:tokens` (hex, arbitrary values, child components in routes, small buttons), `check:architecture` (import direction) | Magic numbers, one-off components |
| Visual regression in CI | Playwright `toHaveScreenshot()` per rewritten page at 390 / 768 / 1440 against an approved baseline (`tests/qa/visual/`) | Any later change that shifts an approved page |
| Accessibility in CI | `@axe-core/playwright` on the same pages | Missing labels, low contrast, small targets |
| Review | Codex GitHub review reads "Code Review Rules" in `AGENTS.md`; humans use `checklist.md` | What the tools miss |

A page's visual baseline is recorded **only after** the product owner approves its screenshots against the canvas. From then on, any change to that page's pixels needs an explicit baseline update in the PR, reviewed by a human.

## 8. References

This process follows common design-system team practice: build components in isolation (here the `/components` page plays Storybook's role) before composing pages, review components against a checklist, give every component an owner, and always ask "can we reuse something?" before creating anything new.
