#!/usr/bin/env bash
# Real 2020 forest baseline (design §2.2.4 "Loader thật", D127, #726). See README.md for the whole procedure.
#
#   cd backend
#   bash scripts/forest-baseline/load-forest-baseline.sh load <generated.sql>   # 1. areas + coverage of the version
#   #   2. run product-service with PLOT_FOREST_BASELINE_DATASET_VERSION=<version> (the default) and restart it
#   bash scripts/forest-baseline/load-forest-baseline.sh recheck [version]      # 3. UNVERIFIED in coverage -> PENDING
#   bash scripts/forest-baseline/load-forest-baseline.sh spot-check [version]   # known forest / coffee labels
#
# Not a Flyway migration. Loading again replaces only that dataset version's rows.
set -euo pipefail

DB_PASS="${DB_PASSWORD:-password}"
CONTAINER="${PRODUCT_DB_CONTAINER:-product-db}"
DIR="$(cd "$(dirname "$0")" && pwd)"
DEFAULT_VERSION="nf2020v1-forty2020v1-a70-b40-daklak"

mysql_product() {
  docker exec -i "$CONTAINER" mysql --default-character-set=utf8mb4 -uroot -p"$DB_PASS" product_db "$@"
}

with_version() {
  # prepends SET @dataset_version so the SQL file stays a plain file
  local version="$1" file="$2"
  { printf "SET @dataset_version = '%s';\n" "${version//\'/\'\'}"; cat "$file"; } | mysql_product --table
}

case "${1:-}" in
  load)
    sql="${2:?usage: load <generated.sql>}"
    echo "→ Loading $(basename "$sql") into $CONTAINER/product_db"
    mysql_product < "$sql"
    echo "Done. Next: run product-service with that dataset version, restart it, then run: $0 recheck"
    ;;
  recheck)
    with_version "${2:-$DEFAULT_VERSION}" "$DIR/recheck-unverified.sql"
    ;;
  spot-check)
    with_version "${2:-$DEFAULT_VERSION}" "$DIR/spot-check.sql"
    ;;
  *)
    sed -n '2,10p' "$0"
    exit 1
    ;;
esac
