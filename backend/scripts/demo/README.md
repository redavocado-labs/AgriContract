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

# Buyer out of money (D122)

The bank mock keeps no account balance, so a lock never fails for lack of money on its own. On the demo stack
(`compose.demo.yml` sets `BANK_DEMO_CONTROLS_ENABLED=true` for bank-service) a switch per user makes every lock of that
user (deposit or milestone) answer `bank.lock_failed` with `INSUFFICIENT_BALANCE`, without writing the ledger
(bank design §3.6).

```bash
cd backend
bash scripts/demo/set-insufficient-funds.sh <buyerUserId> on    # buyer has run out of money
bash scripts/demo/set-insufficient-funds.sh <buyerUserId> off   # buyer has topped up
```

Bruno has the same two calls for `buyer1`: `tests/api/bank-service/01-demo-buyer-out-of-money.bru` and
`02-demo-buyer-topped-up.bru`.

Demo of the milestone funding failure (BF-05, #239):

1. Turn the switch **on** for the buyer before a milestone's funding date.
2. The funding job locks the milestone, the bank answers `INSUFFICIENT_BALANCE`, the cure window starts and the buyer
   is mailed.
3. An OPERATOR retry while the switch is still on fails again and keeps only the remaining cure days (D117).
4. Turn the switch **off**, retry again: the lock records and the milestone starts. Or let the cure window run out: the
   buyer is at fault and the seller may terminate for breach (#242).

Money already locked is never touched: a lock already in the ledger is still confirmed, and release, refund and seize
ignore the switch. Without `BANK_DEMO_CONTROLS_ENABLED=true` the endpoint is a 404 and nobody is ever short of money.

# Province boundaries (`free-gis-data-34-2025-07`)

The origin province cross-check (#141, D107, design §2.2.2) compares the province a seller declares with the provinces
the plot's coordinates touch. Without boundaries every plot gets "no verdict", and the mismatch warning on "Lô đất của
tôi" and the `PROVINCE_MISMATCH` review in the Operator queue never appear.

**Source** (cite it, as the dataset asks): Nguyễn Duy Liêm. (2025). *Dữ liệu GIS Việt Nam* (Vietnam GIS Data).
<https://github.com/nguyenduy1133/Free-GIS-Data>, `Provinces.geojson` of the post-2025 divisions: the 34 provinces
after Resolution 202/2025/QH15, synced from GSO (design §2.2.3). A community dataset, not the official map of the
Department of Survey; enough for a non-blocking check.

## Load it

```bash
cd backend
docker compose up -d                          # product-service reads free-gis-data-34-2025-07 by default
bash scripts/demo/load-province-boundaries.sh
```

- The script runs `province-boundaries-free-gis-data-34-2025-07.sql` in `product-db`. It is not a Flyway migration,
  and running it again replaces only that dataset version's rows.
- Load it **before** creating the demo plots. The check runs when a plot is registered, and again when its shape or
  declared province is edited (`updatePlot`). A plot registered before the load has no verdict until it is edited.
- The order with the forest baseline does not matter; load both before the demo plots.

## What a plot gets

| Pin (longitude, latitude) | Declared province | Result |
|---|---|---|
| Buôn Ma Thuột, 108.04 E, 12.67 N | Lâm Đồng | `provinceMismatch: true` on `GET /api/v1/plots`, and a `PROVINCE_MISMATCH` review in the Operator queue |
| Buôn Ma Thuột, 108.04 E, 12.67 N | Đắk Lắk | no mismatch, no review |
| on the Đắk Lắk / Lâm Đồng border, e.g. 107.98425 E, 12.44587 N | either | no mismatch: a border plot matches every province it touches |
| at sea or outside Viet Nam | any | no verdict, never a mismatch |

The mismatch never blocks the plot or a listing. The review asks for a cadastral extract (UC10), which states the
parcel's province.

## The data file

`province-boundaries-free-gis-data-34-2025-07.sql` is generated by `province_boundaries_to_sql.py` from the source
`Provinces.geojson` (standard library Python, no GIS tools):

```bash
python3 scripts/demo/province_boundaries_to_sql.py Provinces.geojson \
  > scripts/demo/province-boundaries-free-gis-data-34-2025-07.sql
```

- **Simplified** with Douglas-Peucker at 0.002° (about 220 m), from about 356,000 points to about 22,000, so the file
  stays under 0.5 MB. Each border stretch two provinces share is simplified once for both, so no gap or overlap opens
  between neighbours. Islets smaller than that tolerance are dropped.
- **Mapped by the source's `Ma` code**, not by name: in the source, code 31 (Đồng Tháp, merged with Tiền Giang)
  carries a copy of Lạng Sơn's attributes. The converter checks every other name, that feature 31 lies in the Mekong
  delta, and that all 34 provinces appear once.
- `ProvinceBoundaryDataTest` loads this file on MySQL and checks the table above.
