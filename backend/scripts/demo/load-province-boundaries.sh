#!/usr/bin/env bash
# Loads the 34-province boundaries (Free-GIS-Data, design §2.2.3) into product_db.province_boundary for the origin
# province cross-check (#141, D107). Without them every plot gets "no verdict" and no province mismatch is ever shown.
#
#   cd backend
#   docker compose up -d                     # product-service reads free-gis-data-34-2025-07 by default
#   bash scripts/demo/load-province-boundaries.sh
#
# Source (cite it, as the dataset asks): Nguyễn Duy Liêm. (2025). Dữ liệu GIS Việt Nam (Vietnam GIS Data).
# https://github.com/nguyenduy1133/Free-GIS-Data. The committed SQL is simplified (about 220 m); regenerate it with
# province_boundaries_to_sql.py.
#
# Not a Flyway migration. Re-running it replaces only the rows of dataset version free-gis-data-34-2025-07.
# Load it before the demo plots are created: the check runs when a plot is registered or edited.
set -euo pipefail

DB_PASS="${DB_PASSWORD:-password}"
CONTAINER="${PRODUCT_DB_CONTAINER:-product-db}"
DIR="$(cd "$(dirname "$0")" && pwd)"

echo "→ Loading province boundaries free-gis-data-34-2025-07 into $CONTAINER/product_db (source: Free-GIS-Data)"
docker exec -i "$CONTAINER" mysql --default-character-set=utf8mb4 -uroot -p"$DB_PASS" product_db \
  < "$DIR/province-boundaries-free-gis-data-34-2025-07.sql"

echo "Done. product-service reads PLOT_PROVINCE_BOUNDARY_DATASET_VERSION=free-gis-data-34-2025-07 by default."
