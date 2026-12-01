---
description: Self-review a UI change against the rules before opening a PR
---

# /review-ui

1. Run the commands in `AGENTS.md` §3: `npm run typecheck && npm run lint && npm run check:architecture && npm run check:tokens && npm run check:contracts && npm test`. Fix failures first.
2. Open the screen at 390, 768 and 1440 px. Take all three screenshots and compare them with the canvas artboards linked in the spec.
3. Go through `docs/fe/checklist.md` line by line. For any line that fails, note the rule ID and fix it.
4. Search the diff for frequent violations:
   - `#[0-9a-fA-F]{3,6}`, `text-[`, `rounded-[`, `max-w-[` in components or pages (S-01, S-04).
   - A second `function [A-Z]` in a `src/routes/*.tsx` file (R-06).
   - `status ===` or role comparisons that show/hide buttons inside a component (R-07).
   - `<Button size="sm"` or `size="xs"` outside a table (A-02).
   - `flex-wrap` in page-level layout (L-01).
   - Three or more tiles in one row without a phone fallback (M-01).
   - Literal text and `{variable}` as direct children of a flex or grid element (M-10).
   - `onClick` on a `div` or `span` (A-01).
   - Enum values, operationIds or service names visible on screen (C-06).
5. If the page has an approved visual baseline, run `npm run test:e2e` and either confirm it passes or call out the baseline change.
6. In the PR description record: command results, screenshots, the rule IDs checked, and open questions.
