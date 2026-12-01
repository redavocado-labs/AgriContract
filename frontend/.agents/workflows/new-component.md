---
description: Add a prop to or create a shared component without making a copy
---

# /new-component

1. Find the component in `docs/fe/components.md` with the closest shape.
2. Ask: **would adding one prop solve it?** If yes, change that component, add the new variant to the showcase, update its row in `components.md`. Stop here.
3. Otherwise decide where it lives:
   - No domain knowledge, used in ≥ 2 domains: `src/shared/ui/<name>.tsx` (use `cva` + `cn` like the existing shadcn files).
   - Page shell: `src/shared/layout/`.
   - Domain knowledge of one domain: `src/features/<domain>/components/`, exported via `index.ts` if another domain needs it.
4. Write the component:
   - Only tokens from `docs/fe/style.md`.
   - Internal layout with fixed-column grids; phone behaviour per `docs/fe/layout.md` §5.
   - Numbers, money, dates `whitespace-nowrap`. Strings with variables are prebuilt (rule M-10).
   - Semantic root element (`button`, `a`, `li`, `section`…) with the needed `aria-*`.
   - If a canvas artboard exists for it (`#artboard-<Name>`), match it.
5. Add it to `src/routes/component-showcase.tsx` and `mobile-component-showcase.tsx` with: default, long text, loading, empty, error, disabled. Write a behaviour test in `tests/`.
6. Add an entry to `docs/fe/components.md` using the template in §3 of that file, in the **same PR**.
7. Run `npm run check:architecture` (import direction) and `npm run check:tokens`.
8. Separate PR if the change is bigger than one prop. Request review from the component owner.
