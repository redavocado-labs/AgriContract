#!/usr/bin/env bash
# Demo stack: backend + demo overlay (forest baseline demo-daklak-v1, bank "out of money" switch), seed data,
# frontend on :5173 pointed at the gateway on :8080. Keeps the databases: to start from clean data use reset.sh.
#   bash demo/up.sh                  # stack + SQL seed + API seed (the API seed skips itself when data exists)
#   SKIP_API_SEED=1 bash demo/up.sh  # without the API seed
set -euo pipefail
DEMO="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACKEND="$DEMO/../backend"
FRONTEND="$DEMO/../frontend"
cd "$BACKEND"

echo "==> PDF signing key (D154): made once in ~/.config/agricontract/, then always the same"
# A key named in the shell or in .env wins; otherwise the default one is made (first run) or reused.
env_value() { sed -n "s/^$1=//p" .env 2> /dev/null | tail -1; }
if [[ -z "${DOCUMENT_SIGNING_KEYSTORE_FILE:-}" && -z "$(env_value DOCUMENT_SIGNING_KEYSTORE_FILE)" ]]; then
  SIGNING_ENV="$(bash scripts/generate-document-signing-key.sh)"
  export DOCUMENT_SIGNING_KEYSTORE_FILE="$(sed -n 's/^DOCUMENT_SIGNING_KEYSTORE_FILE=//p' <<< "$SIGNING_ENV")"
  export DOCUMENT_SIGNING_KEYSTORE_PASSWORD="$(sed -n 's/^DOCUMENT_SIGNING_KEYSTORE_PASSWORD=//p' <<< "$SIGNING_ENV")"
fi

echo "==> Backend stack (docker-compose.yml + compose.demo.yml)"
docker compose -f docker-compose.yml -f compose.demo.yml up -d

echo "==> Waiting for the gateway and Keycloak"
for i in $(seq 1 90); do
  if curl -sf -o /dev/null http://localhost:8180/realms/agricontract/.well-known/openid-configuration \
     && curl -s -o /dev/null -w '%{http_code}' http://localhost:8080/api/v1/listings | grep -qE '^(200|401)$'; then
    echo "   ready"; break
  fi
  sleep 5
  [[ $i == 90 ]] && { echo "   gateway/keycloak not ready after 7.5 min"; exit 1; }
done

echo "==> Keycloak: web origin of the frontend client must be exactly http://localhost:5173 (no trailing /)"
KC_ADMIN_TOKEN=$(curl -s -X POST http://localhost:8180/realms/master/protocol/openid-connect/token \
  -d "client_id=admin-cli&grant_type=password&username=${KEYCLOAK_ADMIN:-admin}&password=${KEYCLOAK_ADMIN_PASSWORD:-admin}" \
  | python3 -c "import json,sys;print(json.load(sys.stdin)['access_token'])")
KC_CLIENT=$(curl -s -H "Authorization: Bearer $KC_ADMIN_TOKEN" \
  "http://localhost:8180/admin/realms/agricontract/clients?clientId=agricontract-frontend")
KC_CLIENT_ID=$(echo "$KC_CLIENT" | python3 -c "import json,sys;print(json.load(sys.stdin)[0]['id'])")
echo "$KC_CLIENT" | python3 -c "import json,sys;c=json.load(sys.stdin)[0];c['webOrigins']=['http://localhost:5173'];print(json.dumps(c))" \
  | curl -s -o /dev/null -w "   webOrigins PUT %{http_code}\n" -X PUT -H "Authorization: Bearer $KC_ADMIN_TOKEN" \
      -H "Content-Type: application/json" --data @- \
      "http://localhost:8180/admin/realms/agricontract/clients/$KC_CLIENT_ID"

echo "==> Seed profiles + coffee category, demo forest baseline"
docker compose exec -T user-db mysql --default-character-set=utf8mb4 -uroot -ppassword user_db    < scripts/seed/02-user-db.sql
docker compose exec -T product-db mysql --default-character-set=utf8mb4 -uroot -ppassword product_db < scripts/seed/01-product-db.sql
PRODUCT_DB_CONTAINER=$(docker compose ps -q product-db | xargs docker inspect -f "{{.Name}}" | tr -d /) bash scripts/demo/load-province-boundaries.sh
PRODUCT_DB_CONTAINER=$(docker compose ps -q product-db | xargs docker inspect -f "{{.Name}}" | tr -d /) bash scripts/demo/load-demo-forest-baseline.sh

echo "==> Frontend on http://localhost:5173 (log: /tmp/agricontract-demo-fe.log)"
if ! curl -sf -o /dev/null http://localhost:5173; then
  (cd "$FRONTEND" && VITE_API_BASE_URL=http://localhost:8080 VITE_USE_MOCKS=false VITE_MOCK_API= \
     nohup setsid npx vite --port 5173 --strictPort > /tmp/agricontract-demo-fe.log 2>&1 < /dev/null &) > /dev/null 2>&1
  for i in $(seq 1 30); do curl -sf -o /dev/null http://localhost:5173 && break; sleep 1; done
fi

echo "==> Seed plots, listings and contracts through the API (skip with SKIP_API_SEED=1)"
[[ "${SKIP_API_SEED:-}" == 1 ]] || node "$DEMO/seed/seed-demo-data.mjs"

cat <<'EOF'

Demo ready.
  Web        http://localhost:5173
  MailHog    http://localhost:8025   (OTP ký hợp đồng, email xác minh, mail Level 2)
  Keycloak   http://localhost:8180   (admin console)
  Password của mọi actor: pass123

Mở cửa sổ cho từng actor:  bash demo/actors.sh
  File để upload:            demo/files/ (tạo lại: python3 demo/files/make-demo-files.py)
  Xoá sạch và seed lại:      bash demo/reset.sh
EOF
