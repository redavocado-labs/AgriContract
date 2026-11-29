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
