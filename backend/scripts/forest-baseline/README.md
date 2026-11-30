# Real 2020 forest baseline (`nf2020v1-forty2020v1-a70-b40-daklak`)

Loads the forest baseline that the forest check (design §2.2.4, V9) compares plots with, from two open 2020 maps on
Google Earth Engine instead of the demo rectangles (`scripts/demo`, `demo-daklak-v1`). Decided in design §2.2.4
"Loader thật" (D127, #726). The repo holds the script only. The generated SQL is data and is not committed (`out/` is
ignored).

## Sources and licences

| Dataset | Earth Engine asset | Used | Licence |
|---|---|---|---|
| Natural Forests of the World 2020 | `projects/nature-trace/assets/forest_typology/natural_forest_2020_v1_0_collection` | band `B0` = `p_nf` | CC-BY 4.0, attribution: "This dataset is produced by Google" |
| Forest Typology (ForTy) 2020 v1.0 | `projects/nature-trace/assets/forest_typology/forest_typology_2020_v1_0_collection` | `PrimaryForest + NaturallyRegeneratingForest` = `p_forty` | CC-BY 4.0 (see note) |

- Natural Forests: Neumann et al., "Natural forests of the world: A 2020 baseline for deforestation and degradation
  monitoring", doi:10.31223/X5ZX6P.
- ForTy: Georgieva et al., "Global forest typology at 10-meter resolution for forest and land-use monitoring",
  doi:10.31223/X58R27.
- **Licence note (ForTy, checked 30/11/2026):** the Earth Engine catalog page says CC-BY 4.0, but its attribution line
  is still a placeholder. The DeepMind announcement only says "open license". The `google-deepmind/forest_typology`
  repo licenses its non-software materials under CC-BY 4.0. The ForTy **v1 benchmark** dataset in that repo is
  CC-BY-SA 4.0, but that is a different product from this map. Until the catalog publishes the attribution text, the
  credit is the citation above.
- Earth Engine is used under a noncommercial registration (project `agricontract-forest`, Community tier).

## What it builds

Per pixel, with both probabilities on 0..1 (stored as 0..250):

| Rule | Class |
|---|---|
| `p_nf ≥ 0.7` and `p_forty ≥ 0.7` | `NATURAL_FOREST` |
| otherwise `p_nf ≥ 0.4` or `p_forty ≥ 0.4` | `AMBIGUOUS` |
| everything else | not loaded, so `LOW_RISK` inside the coverage |

- Classified at 30 m (Earth Engine resamples the 10 m probabilities). Patches under 0.5 ha (fewer than 6 connected
  30 m pixels) are dropped. Edges are simplified by about 15 m.
- `AMBIGUOUS` areas cover every pixel ≥ 0.4, including the natural forest ones. The check gives `HIGH_RISK` for any
  `NATURAL_FOREST` overlap, so labels are the same as with separate classes. A natural forest patch too small to keep
  still leaves its ground `AMBIGUOUS`, not a `LOW_RISK` hole.
- Coverage = Đắk Lắk (34-province boundary, former Phú Yên included) from the same boundary set as V13
  (`free-gis-data-34-2025-07`). Areas are clipped to it. A plot outside it gets no result: it stays `PENDING`, then
  turns `UNVERIFIED` after the timeout.
- Changing the thresholds means a new `dataset_version`. Another province means a re-run with `--province` (add it to
  `PROVINCES` in the script first).

## Steps

### 1. Earth Engine access (once)

```bash
pip install -r scripts/forest-baseline/requirements.txt     # earthengine-api, shapely
earthengine authenticate                                    # the Google account with access to the project
```

The account needs the roles **Service Usage Consumer** and **Earth Engine Resource Writer** on the Earth Engine
project.

### 2. Generate the SQL (about 15 minutes for Đắk Lắk)

```bash
cd backend
mkdir -p scripts/forest-baseline/out
python scripts/forest-baseline/forest_baseline_to_sql.py --project agricontract-forest \
  > scripts/forest-baseline/out/forest-baseline-nf2020v1-forty2020v1-a70-b40-daklak.sql
```

### 3. Load it, switch, re-check

```bash
bash scripts/forest-baseline/load-forest-baseline.sh load \
  scripts/forest-baseline/out/forest-baseline-nf2020v1-forty2020v1-a70-b40-daklak.sql
# product-service must run with PLOT_FOREST_BASELINE_DATASET_VERSION=nf2020v1-forty2020v1-a70-b40-daklak
# (the default in application.yml and docker-compose.yml); restart it if it ran with another version
bash scripts/forest-baseline/load-forest-baseline.sh recheck
bash scripts/forest-baseline/load-forest-baseline.sh spot-check
```

- `load` replaces the rows of that dataset version only, in one transaction.
- `recheck` runs after the switch (D127). It sends live `UNVERIFIED` plots lying wholly in the new coverage back to
  `PENDING`, with `geo_check_started_at = now` and `geo_check_attempted_at = NULL`. They get the full
  `geoVerificationTimeoutHours` again, and the check job takes them first. `CHECKED` plots are not re-checked. A plot
  is `PENDING` for a few minutes and cannot back a new listing meanwhile.
- `spot-check` labels known places with the same tests as the forest check. Every row must show `ok = 1`:

| Place | Expected |
|---|---|
| Yok Đôn National Park (107.70 E, 12.95 N) | `HIGH_RISK` |
| Chư Yang Sin National Park (108.45 E, 12.40 N) | `HIGH_RISK` |
| Coffee near Buôn Hồ, Ea Drăng, Dray Bhăng and Hòa Thắng | `LOW_RISK` |
| Buôn Ma Thuột centre | `LOW_RISK` |
| Đà Lạt (Lâm Đồng, outside the coverage) | `NO_COVERAGE` |

The coffee points were picked on Earth Engine: ForTy `TreeCropsAndAgroforestry` ≈ 1.0 and no natural-forest
probability within 100 m.

The demo stack (`compose.demo.yml`) still selects `demo-daklak-v1`, and the demo data exists only there.
