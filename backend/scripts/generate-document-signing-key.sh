#!/usr/bin/env bash
# Makes the platform PDF signing key (hash-chain §4.7, D154): a self-signed certificate valid 10 years and its key,
# in one PKCS#12 file, plus a file holding its password. Made ONCE per deployment and kept: the audit chain records
# the first fingerprint it sees, and any other key afterwards raises an alert (no key rotation in Phase 2). Never in
# the repository or an image; demo/reset.sh wipes the databases but keeps these files.
#
#   bash backend/scripts/generate-document-signing-key.sh              # ~/.config/agricontract/document-signing.p12
#   bash backend/scripts/generate-document-signing-key.sh --out DIR    # CI: a fresh key per run
#
# An existing key is kept, never overwritten. Prints the .env lines for docker compose.
set -euo pipefail

DIR="${HOME}/.config/agricontract"
if [[ "${1:-}" == "--out" ]]; then
  DIR="${2:?--out needs a directory}"
elif [[ -n "${1:-}" ]]; then
  echo "usage: $0 [--out DIR]" >&2; exit 2
fi
KEYSTORE="$DIR/document-signing.p12"
PASSWORD_FILE="$DIR/document-signing.password"

if [[ -e "$KEYSTORE" ]]; then
  [[ -s "$PASSWORD_FILE" ]] || { echo "$KEYSTORE exists but $PASSWORD_FILE is missing or empty" >&2; exit 1; }
  echo "Keeping the existing signing key $KEYSTORE (D154: the key is fixed)." >&2
else
  mkdir -p "$DIR"
  chmod 700 "$DIR"
  umask 077
  work="$(mktemp -d)"
  trap 'rm -rf "$work"' EXIT
  openssl rand -hex 24 > "$PASSWORD_FILE"
  openssl req -x509 -newkey rsa:3072 -sha256 -days 3650 -nodes \
    -subj "/CN=AgriContract Document Signing/O=AgriContract/C=VN" \
    -addext "keyUsage=critical,digitalSignature,nonRepudiation" \
    -addext "basicConstraints=critical,CA:FALSE" \
    -keyout "$work/key.pem" -out "$work/cert.pem" 2> /dev/null
  openssl pkcs12 -export -name agricontract-document-signing -inkey "$work/key.pem" -in "$work/cert.pem" \
    -out "$KEYSTORE" -passout "file:$PASSWORD_FILE"
  echo "Made the signing key $KEYSTORE." >&2
fi

openssl pkcs12 -in "$KEYSTORE" -passin "file:$PASSWORD_FILE" -nokeys 2> /dev/null \
  | openssl x509 -noout -fingerprint -sha256 -enddate >&2

cat <<EOF
DOCUMENT_SIGNING_KEYSTORE_FILE=$KEYSTORE
DOCUMENT_SIGNING_KEYSTORE_PASSWORD=$(cat "$PASSWORD_FILE")
EOF
