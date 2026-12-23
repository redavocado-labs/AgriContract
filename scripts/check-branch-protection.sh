#!/usr/bin/env bash
# Fails when the protection of main no longer requires one approval and the ci-gate check, or allows force pushes or
# deletion (verification matrix 26d, governance §2). It reads refUpdateRule, the rule as it applies to the token:
# run it with a token that is not an administrator's (the workflow token), because GitHub reports no requirement to
# someone who may bypass it.
# Needs GH_TOKEN and REPO=owner/name. RULE_JSON replaces the API answer in tests.
set -euo pipefail

if [ -z "${RULE_JSON:-}" ]; then
  RULE_JSON="$(gh api graphql -F owner="${REPO%%/*}" -F name="${REPO##*/}" -f query='
    query($owner: String!, $name: String!) {
      repository(owner: $owner, name: $name) {
        ref(qualifiedName: "refs/heads/main") {
          refUpdateRule {
            requiredApprovingReviewCount
            requiredStatusCheckContexts
            allowsForcePushes
            allowsDeletions
          }
        }
      }
    }' --jq '.data.repository.ref.refUpdateRule')"
fi
echo "main: $RULE_JSON"

status=0
require() {
  if ! jq -e "$1" <<<"$RULE_JSON" > /dev/null; then
    echo "::error::Branch protection of main: $2"
    status=1
  fi
}
require '. != null' "main is not protected"
require '(.requiredApprovingReviewCount // 0) >= 1' "a pull request must need at least one approval"
require '(.requiredStatusCheckContexts // []) | index("ci-gate") != null' "the ci-gate check must be required"
require '.allowsForcePushes == false' "force pushes must be refused"
require '.allowsDeletions == false' "deletion must be refused"
exit $status
