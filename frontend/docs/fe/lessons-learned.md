# lessons-learned.md — Post-redesign lessons learned (PR #865)

Concrete pitfalls caught during the G0–G5 frontend redesign, Waves 1–6, and CI hardening. Read this before touching icons, tests, forms, or layout.

## 1. Self-hosted Material Symbols subset & offline Playwright CI

- `tests/qa/browser-fixture.ts` intentionally aborts all external origins (including `fonts.googleapis.com`) so Playwright runs deterministically offline.
- Relying on Google Fonts CDN for `Material Symbols Outlined` passes locally if the developer happens to have `MaterialSymbolsOutlined.ttf` installed in `~/.local/share/fonts/`, while failing on `ubuntu-latest` CI with `axe-core` `label-content-name-mismatch` and `color-contrast` because `.ms` spans fall back to raw ASCII words (`menu`, `logout`, `inbox`).
- **Standard:** `Material Symbols Outlined` is self-hosted as a subsetted `.woff2` (`src/assets/fonts/material-symbols-outlined.woff2`, ~10 KB for 91 glyphs) with a manifest (`src/assets/fonts/material-symbols-icons.json`).
- Whenever you add a new Material Symbol icon name, run `npm run icons:sync` and verify with `npm run check:icons`.
- To reproduce the CI font environment locally (ignoring `~/.local/share/fonts`):
  ```bash
  PLAYWRIGHT_BROWSERS_PATH="$HOME/.cache/ms-playwright" HOME=/tmp/empty-home XDG_DATA_HOME=/tmp/empty-xdg npm run test:e2e
  ```

## 2. Always verify without `frontend/.env` (and watch Node 22 jsdom quirks)

- Local dev has `frontend/.env` (`VITE_API_BASE_URL`, `VITE_MOCK_API`), whereas CI has **no `.env`**. Before pushing, verify `npm test`, `npm run build`, and `npm run test:e2e` with `.env` temporarily moved aside.
- In Vitest suites that touch `apiClient`, hoist `vi.stubEnv("VITE_API_BASE_URL", ...)` *before* `apiClient` is imported/initialized; otherwise Axios binds an empty base URL on CI.
- On CI (Node 22 + jsdom), `Blob.stream()` can fail in export tests. Use `responseType: "arraybuffer"` for binary/CSV/ZIP download endpoints tested in Vitest.

## 3. Accessibility (`axe-core`) & Rule A-03

- Never use border tokens (`text-border-strong` `#C9C5B9`, contrast 1.72:1 on white) as foreground color for icons or text. The lightest allowed foreground token is `text-text-muted` (`#4A504B`, rule A-03).
- Always put `aria-hidden="true"` on decorative `<span className="ms">` icons inside buttons, links, or status blocks that already have visible text or an `aria-label`.
- When a trigger button or link (`DropdownMenu`, `BrandLogo`, `Avatar`) already has visible text, do not override it with a mismatched `aria-label` (triggers WCAG 2.5.3 `label-content-name-mismatch`).

## 4. Component size ceiling (R-08) & route hygiene (R-06)

- Keep every `.tsx` component and route file under 300 lines (excluding `src/mocks/` and `src/routes/component-showcase.tsx`). Split along real domain, tab, modal, or form-section boundaries rather than cramming multi-step flows into one file.
- Place shared non-component helpers and constant maps in `.ts` files (not `.tsx`) to avoid `oxlint` `react(only-export-components)` warnings.

## 5. Shared form error mapping & production bundle budget

- Wire `applyServerFieldErrors` consistently across all `react-hook-form` forms (including nested `terms.*` field paths) instead of implementing ad-hoc error banners per feature.
- Keep stable vendor chunks (`vendor-react`, `vendor-query`, `vendor-keycloak`) split in `vite.config.ts` and lazy-load heavy routes (`recharts`, `leaflet`) so `npm run check:bundle` stays under its gzip limits (250 KB initial / 125 KB per deferred chunk / 700 KB total).
