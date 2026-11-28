#!/usr/bin/env bash
# Prepares the local SonarQube server for analysis: replaces the default admin password with
# SONARQUBE_ADMIN_PASSWORD from deploy/.env and stores a fresh analysis token as SONAR_TOKEN in
# deploy/.env. Safe to run repeatedly. Needs only bash, curl, sed and awk (macOS and Linux).
# Local analysis only: SonarQube is not a CI gate (AD-14).
set -euo pipefail

ENV_FILE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/.env"
SONARQUBE_URL="${SONARQUBE_URL:-http://127.0.0.1:19000}"
TOKEN_NAME="auth-service-analysis"

fail() { echo "sonarqube-bootstrap: $*" >&2; exit 1; }

[ -f "$ENV_FILE" ] || fail "$ENV_FILE not found; copy deploy/.env.example to deploy/.env first"
ADMIN_PASSWORD="$(grep -E '^SONARQUBE_ADMIN_PASSWORD=' "$ENV_FILE" | head -1 | cut -d= -f2-)"
[ -n "$ADMIN_PASSWORD" ] || fail "SONARQUBE_ADMIN_PASSWORD is not set in $ENV_FILE"

echo "Waiting for SonarQube at $SONARQUBE_URL ..."
up=no
for _ in $(seq 1 60); do
  if curl -fsS -m 5 "$SONARQUBE_URL/api/system/status" 2>/dev/null | grep -q '"status":"UP"'; then up=yes; break; fi
  sleep 5
done
[ "$up" = yes ] || fail "SonarQube is not reachable at $SONARQUBE_URL (is the stack up?)"

authenticates() { # $1 = password
  curl -fsS -m 10 -u "admin:$1" "$SONARQUBE_URL/api/authentication/validate" 2>/dev/null | grep -q '"valid":true'
}

if authenticates "$ADMIN_PASSWORD"; then
  echo "Admin password is already set."
elif authenticates "admin"; then
  CHANGE_RESULT="$(curl -sS -m 10 -u "admin:admin" -X POST "$SONARQUBE_URL/api/users/change_password" \
    --data-urlencode "login=admin" --data-urlencode "previousPassword=admin" \
    --data-urlencode "password=$ADMIN_PASSWORD")" || fail "could not reach SonarQube to change the admin password"
  # Success is an empty body; otherwise SonarQube explains what is wrong (it never echoes the password).
  [ -z "$CHANGE_RESULT" ] || fail "SonarQube rejected the admin password: $CHANGE_RESULT"
  echo "Admin password changed."
else
  fail "cannot sign in as admin with the default or the configured password"
fi

# Replace the previous analysis token so reruns never accumulate tokens.
curl -fsS -m 10 -u "admin:$ADMIN_PASSWORD" -X POST "$SONARQUBE_URL/api/user_tokens/revoke" \
  --data-urlencode "name=$TOKEN_NAME" >/dev/null || fail "could not revoke the previous token"
RESPONSE="$(curl -fsS -m 10 -u "admin:$ADMIN_PASSWORD" -X POST "$SONARQUBE_URL/api/user_tokens/generate" \
  --data-urlencode "name=$TOKEN_NAME" --data-urlencode "type=USER_TOKEN")" || fail "could not generate a token"
TOKEN="$(printf '%s' "$RESPONSE" | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')"
[ -n "$TOKEN" ] || fail "the token response had no token"

# Update or append SONAR_TOKEN via a temporary file (no sed -i: differs between macOS and Linux).
TMP="$(mktemp "$ENV_FILE.XXXXXX")"
trap 'rm -f "$TMP"' EXIT
awk -v token="$TOKEN" 'BEGIN { done = 0 }
  /^SONAR_TOKEN=/ { print "SONAR_TOKEN=" token; done = 1; next }
  { print }
  END { if (!done) print "SONAR_TOKEN=" token }' "$ENV_FILE" > "$TMP"
chmod --reference="$ENV_FILE" "$TMP" 2>/dev/null || chmod 600 "$TMP"
mv "$TMP" "$ENV_FILE"
trap - EXIT

echo "SonarQube is ready; SONAR_TOKEN was written to $ENV_FILE."
