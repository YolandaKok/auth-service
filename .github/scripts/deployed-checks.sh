#!/usr/bin/env bash
# Three public checks of a deployed environment, without credentials: the admin UI answers, Keycloak's OIDC discovery names this
# domain as issuer, and the API refuses a request without a token. Every check runs; the exit status is 1 if one failed.
# Usage: deployed-checks.sh <base-url>   (for example https://auth-service-demo.click)
# Environment: KEYCLOAK_REALM (default authservice).
set -uo pipefail

if (($# != 1)); then
  echo "Usage: $0 <base-url>" >&2
  exit 2
fi
base="${1%/}"
realm="${KEYCLOAK_REALM:-authservice}"
failures=0

report() { # name, status (ok|FAIL), expected, actual
  printf '%s %s: expected %s, got %s\n' "$2" "$1" "$3" "$4"
  if [[ "$2" != ok ]]; then failures=$((failures + 1)); fi
}

# A transient 502/503 right after the rollout is retried; a failed connection prints 000, which is reported as "no answer".
retry=(--retry 5 --retry-delay 5 --retry-all-errors)

status_of() {
  local code
  code="$(curl -sS -o /dev/null -w '%{http_code}' --max-time 30 "${retry[@]}" "$@" 2>/dev/null)" || code="no answer"
  echo "$code"
}

check_status() { # name, expected status, url
  local actual
  actual="$(status_of "$3")"
  if [[ "$actual" == "$2" ]]; then report "$1" ok "$2" "$actual"; else report "$1" FAIL "$2" "$actual"; fi
}

check_status "admin UI ${base}/" 200 "${base}/"

discovery="${base}/realms/${realm}/.well-known/openid-configuration"
expected_issuer="${base}/realms/${realm}"
if body="$(curl -sS --fail --max-time 30 "${retry[@]}" "$discovery" 2>/dev/null)"; then
  actual_issuer="$(jq -r '.issuer // "no issuer"' <<<"$body" 2>/dev/null || echo "not JSON")"
else
  actual_issuer="no answer"
fi
if [[ "$actual_issuer" == "$expected_issuer" ]]; then
  report "Keycloak issuer ${discovery}" ok "$expected_issuer" "$actual_issuer"
else
  report "Keycloak issuer ${discovery}" FAIL "$expected_issuer" "$actual_issuer"
fi

check_status "API without a token ${base}/api/me" 401 "${base}/api/me"

if ((failures > 0)); then
  echo "${failures} check(s) failed"
  exit 1
fi
echo "All deployed checks passed."
