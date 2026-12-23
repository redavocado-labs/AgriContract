#!/usr/bin/env bash
# Proves check-branch-protection.sh passes the wanted rule and fails on each drift (matrix 26d). No network.
set -euo pipefail
check="$(dirname "$0")/check-branch-protection.sh"
good='{"requiredApprovingReviewCount":1,"requiredStatusCheckContexts":["ci-gate"],"allowsForcePushes":false,"allowsDeletions":false}'

RULE_JSON="$good" bash "$check" > /dev/null || { echo "FAIL  the wanted rule was refused"; exit 1; }
for drift in '.requiredApprovingReviewCount=0' '.requiredApprovingReviewCount=null' '.requiredStatusCheckContexts=[]' \
    '.requiredStatusCheckContexts=["other"]' '.allowsForcePushes=true' '.allowsDeletions=true' 'null'; do
  if RULE_JSON="$(jq -c "$drift" <<<"$good")" bash "$check" > /dev/null; then
    echo "FAIL  not caught: $drift"
    exit 1
  fi
done
echo "OK    branch protection check"
