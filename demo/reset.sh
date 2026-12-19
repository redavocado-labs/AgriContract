#!/usr/bin/env bash
# Start the demo from clean data: removes every container and volume of the demo stack (all databases, Keycloak,
# MinIO, RabbitMQ, MailHog), then runs up.sh, which rebuilds the stack and seeds it (SQL + API).
#   bash demo/reset.sh        # asks first
#   bash demo/reset.sh -y     # no question
# Only the compose project of backend/ is touched; other stacks on this machine are left alone. ~6–10 minutes.
# The PDF signing key in ~/.config/agricontract/ is kept (D154): the fresh audit chain registers the same key again.
set -euo pipefail
DEMO="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$DEMO/../backend"

if [[ "${1:-}" != "-y" ]]; then
  read -r -p "Xoá TOÀN BỘ dữ liệu của stack demo rồi seed lại? [y/N] " answer
  [[ "$answer" == y || "$answer" == Y ]] || { echo "Huỷ."; exit 1; }
fi

echo "==> Removing the demo stack and its volumes"
docker compose -f docker-compose.yml -f compose.demo.yml down -v --remove-orphans

echo "==> Fresh upload files (field photos carry today's date in their EXIF)"
python3 "$DEMO/files/make-demo-files.py" > /dev/null

bash "$DEMO/up.sh"
