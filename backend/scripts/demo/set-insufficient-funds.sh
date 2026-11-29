#!/usr/bin/env bash
# DEMO ONLY (D122): make a user run out of money in the bank mock, or top them up again.
#
#   cd backend
#   docker compose -f docker-compose.yml -f compose.demo.yml up -d     # bank-service has BANK_DEMO_CONTROLS_ENABLED=true
#   bash scripts/demo/set-insufficient-funds.sh <userId> on    # every lock for this user fails INSUFFICIENT_BALANCE
#   bash scripts/demo/set-insufficient-funds.sh <userId> off   # topped up: the next lock (e.g. an OPERATOR retry) records
#
# The call runs inside bank-service's network namespace, so the bank port does not have to be published.
set -euo pipefail

if [[ $# -ne 2 || ( "$2" != "on" && "$2" != "off" ) ]]; then
  echo "usage: $0 <userId> on|off" >&2
  exit 2
fi
USER_ID="$1"
[[ "$2" == "on" ]] && VALUE=true || VALUE=false
DIR="$(cd "$(dirname "$0")" && pwd)"
SECRET="${SERVICE_INTERNAL_SECRET:-$(grep -E '^SERVICE_INTERNAL_SECRET=' "$DIR/../../.env" 2>/dev/null | cut -d= -f2-)}"
if [[ -z "$SECRET" ]]; then
  echo "SERVICE_INTERNAL_SECRET is not set (env or backend/.env)" >&2
  exit 2
fi

STATUS=$(docker run --rm --network "container:${BANK_CONTAINER:-bank-service}" curlimages/curl:8.11.1 \
  -s -o /dev/null -w '%{http_code}' -X PUT \
  -H "X-Internal-Secret: $SECRET" -H 'Content-Type: application/json' \
  -d "{\"insufficient\": $VALUE}" \
  "http://localhost:8086/internal/v1/bank/demo/insufficient-funds/$USER_ID")

case "$STATUS" in
  204) echo "User $USER_ID: insufficient funds $2" ;;
  404) echo "404: bank-service runs without BANK_DEMO_CONTROLS_ENABLED=true (use compose.demo.yml)" >&2; exit 1 ;;
  *)   echo "Unexpected HTTP $STATUS" >&2; exit 1 ;;
esac
