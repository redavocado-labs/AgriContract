#!/usr/bin/env bash
# DEMO ONLY (#725): loads the made-up forest baseline demo-daklak-v1 (NOT ForTy / Natural Forests) into product_db.
#
#   cd backend
#   docker compose -f docker-compose.yml -f compose.demo.yml up -d     # product-service reads demo-daklak-v1
#   bash scripts/demo/load-demo-forest-baseline.sh
#
# Load it before the demo plots are created: a new plot is then checked against it as normal. A plot created before
# the load has already timed out to UNVERIFIED and keeps that label.
set -euo pipefail

DB_PASS="${DB_PASSWORD:-password}"
CONTAINER="${PRODUCT_DB_CONTAINER:-product-db}"
DIR="$(cd "$(dirname "$0")" && pwd)"

echo "→ Loading DEMO forest baseline demo-daklak-v1 into $CONTAINER/product_db (demo data, not ForTy / Natural Forests)"
docker exec -i "$CONTAINER" mysql --default-character-set=utf8mb4 -uroot -p"$DB_PASS" product_db \
  < "$DIR/forest-baseline-demo-daklak.sql"

echo "Done. product-service must run with PLOT_FOREST_BASELINE_DATASET_VERSION=demo-daklak-v1 (compose.demo.yml)."
