# Demo forest baseline (`demo-daklak-v1`)

> **Demo data — NOT ForTy 2020 / Natural Forests 2020.** The forest shapes are invented rectangles around
> Buôn Ma Thuột, Đắk Lắk. Use them only on the demo / test stack. The real loader is #726.

Without a loaded baseline every plot times out to `UNVERIFIED`, so the forest-risk labels, UC11 (field photo) and
UC12 (Operator review) cannot be shown. This loads a small baseline so a plot drawn in the demo area gets an answer
(#725, design §2.3c "Bản đồ rừng cho demo").

## Load it

```bash
cd backend
docker compose -f docker-compose.yml -f compose.demo.yml up -d   # product-service reads demo-daklak-v1
bash scripts/demo/load-demo-forest-baseline.sh
```

- `compose.demo.yml` sets `PLOT_FOREST_BASELINE_DATASET_VERSION=demo-daklak-v1` for product-service.
- The script runs `forest-baseline-demo-daklak.sql` in `product-db`. It is not a Flyway migration, and running it
  again replaces only the demo rows.
- Load it **before** creating the demo plots. A new plot is then checked against it as normal (the forest check
  runs every 60 s). A plot created before the load has already timed out to `UNVERIFIED` and keeps that label.

## What a plot gets

The coordinates are longitude, latitude (WGS84), as in KML.

| Where the plot is drawn | Area | Label |
|---|---|---|
| 108.10–108.14 E, 12.72–12.76 N | `demo-nf-north` (NATURAL_FOREST) | `HIGH_RISK` |
| 107.95–107.98 E, 12.60–12.63 N | `demo-nf-west` (NATURAL_FOREST) | `HIGH_RISK` |
| 108.15–108.18 E, 12.62–12.65 N | `demo-ambiguous-east` (AMBIGUOUS) | `INCONCLUSIVE` |
| elsewhere in 107.90–108.30 E, 12.50–12.85 N (e.g. Buôn Ma Thuột centre 108.04 E, 12.67 N) | coverage only | `LOW_RISK` |
| outside the coverage | — | stays `PENDING`, then `UNVERIFIED` after the timeout |

A `HIGH_RISK` or `INCONCLUSIVE` plot also opens a `FOREST_RISK` review in the Operator queue (UC12), and the
seller can send a field photo for it (UC11).
