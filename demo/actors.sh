#!/usr/bin/env bash
# One Firefox window per actor, each with its own profile, so every actor keeps its own Keycloak session
# and they can all be signed in side by side.
#   bash demo/actors.sh                 # all actors
#   bash demo/actors.sh buyer1 seller1  # only these
#   bash demo/actors.sh operator2 arbitrator2 inspector2  # second staff for two-person flows
# Login: <username> / pass123. Profiles live under ~/.cache/agricontract-demo-profiles (delete to reset sessions).
set -euo pipefail
URL="${DEMO_URL:-http://localhost:5173/login}"
ROOT="$HOME/.cache/agricontract-demo-profiles"
ACTORS=("$@")
[[ ${#ACTORS[@]} -eq 0 ]] && ACTORS=(buyer1 seller1 inspector1 operator1 arbitrator1 admin1)

mkdir -p "$ROOT"
for actor in "${ACTORS[@]}"; do
  dir="$ROOT/$actor"
  mkdir -p "$dir"
  # the window title shows which actor it is
  cat > "$dir/user.js" <<EOF
user_pref("browser.startup.homepage_override.mstone", "ignore");
user_pref("datareporting.policy.dataSubmissionPolicyBypassNotification", true);
user_pref("browser.shell.checkDefaultBrowser", false);
user_pref("privacy.webrtc.legacyGlobalIndicator", false);
EOF
  nohup firefox --no-remote --profile "$dir" --new-window "$URL" >/dev/null 2>&1 &
  echo "opened $actor  ->  login: $actor / pass123"
  sleep 1
done
