#!/usr/bin/env bash
# DEMO ONLY (#725): loads the made-up forest baseline demo-daklak-v1 (NOT ForTy / Natural Forests) into product_db.
#
#   cd backend
#   docker compose -f docker-compose.yml -f compose.demo.yml up -d     # product-service reads demo-daklak-v1
#   bash scripts/demo/load-demo-forest-baseline.sh [--recheck]
#
# --recheck also puts plots that already timed out to UNVERIFIED inside the demo coverage back to PENDING, so the
# forest check (every PLOT_FOREST_BASELINE_CHECK_MS, 60 s by default) labels them again. Without it only new or
# re-imported plots get a demo answer.
set -euo pipefail

DB_PASS="${DB_PASSWORD:-password}"
CONTAINER="${PRODUCT_DB_CONTAINER:-product-db}"
DIR="$(cd "$(dirname "$0")" && pwd)"

echo "→ Loading DEMO forest baseline demo-daklak-v1 into $CONTAINER/product_db (demo data, not ForTy / Natural Forests)"
docker exec -i "$CONTAINER" mysql --default-character-set=utf8mb4 -uroot -p"$DB_PASS" product_db \
  < "$DIR/forest-baseline-demo-daklak.sql"

if [[ "${1:-}" == "--recheck" ]]; then
  echo "→ Re-queueing UNVERIFIED plots inside the demo coverage"
  docker exec -i "$CONTAINER" mysql --default-character-set=utf8mb4 -uroot -p"$DB_PASS" product_db <<'SQL'
UPDATE plot_registry_entry p
JOIN forest_baseline_coverage c ON c.dataset_version = 'demo-daklak-v1' AND ST_Within(p.geo_json, c.extent)
-- imported_at moves to now so the timeout job (6 h) does not make them UNVERIFIED again before the check runs
SET p.geo_verification_status = 'PENDING', p.geo_check_attempted_at = NULL, p.imported_at = UTC_TIMESTAMP(6)
WHERE p.geo_verification_status = 'UNVERIFIED';
SELECT ROW_COUNT() AS plots_requeued;
SQL
fi

echo "Done. product-service must run with PLOT_FOREST_BASELINE_DATASET_VERSION=demo-daklak-v1 (compose.demo.yml)."
