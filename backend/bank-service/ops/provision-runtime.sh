#!/usr/bin/env bash
set -euo pipefail

: "${BANK_RUNTIME_DB_PASSWORD:?BANK_RUNTIME_DB_PASSWORD must be set}"

# Use MySQL's backslash escapes with an explicit session SQL mode.
password=${BANK_RUNTIME_DB_PASSWORD//\\/\\\\}
password=${password//\'/\'\'}
grants_file="$(dirname -- "${BASH_SOURCE[0]}")/grants.sql"

{
  printf "SET SESSION sql_mode = '';\n"
  printf "CREATE USER IF NOT EXISTS 'bank_runtime'@'%%' IDENTIFIED BY '%s';\n" "$password"
  printf "ALTER USER 'bank_runtime'@'%%' IDENTIFIED BY '%s';\n" "$password"
  cat "$grants_file"
} | mysql --binary-mode --protocol=TCP --ssl-mode=REQUIRED --user=root
