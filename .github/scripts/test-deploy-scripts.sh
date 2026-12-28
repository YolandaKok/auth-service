#!/usr/bin/env bash
# Self-test of deploy-ecs.sh, deployed-checks.sh and ecs-report.sh with stubbed `aws` and `curl`: no network, no AWS.
# Usage: .github/scripts/test-deploy-scripts.sh
# shellcheck disable=SC2015 # "a && pass || fail" is fine: pass and fail never fail
set -uo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0
mkdir -p "$work/bin"

fail() { echo "FAIL: $1"; failures=$((failures + 1)); }
pass() { echo "ok   $1"; }

# ---------------------------------------------------------------- ecs-report.sh
report="$("$here/ecs-report.sh" <<'JSON'
{"services":[{"serviceName":"auth-service-dev-keycloak","desiredCount":1,"runningCount":1,
  "deployments":[{"status":"PRIMARY","taskDefinition":"arn:aws:ecs:eu-central-1:1:task-definition/auth-service-dev-keycloak:7","rolloutState":"FAILED","rolloutStateReason":"ECS deployment circuit breaker: tasks failed | to start."}],
  "events":[{"message":"service auth-service-dev-keycloak rolling back"}]}],
 "failures":[]}
JSON
)"
grep -q "| auth-service-dev-keycloak | 1 / 1 | PRIMARY | auth-service-dev-keycloak:7 | FAILED | ECS deployment circuit breaker: tasks failed / to start" <<<"$report" \
  && pass "the report shows service, rollout state and reason" || fail "the failed deployment and its reason are not in the report"

# ---------------------------------------------------------------- deploy-ecs.sh with a stub aws
# The stub logs every call. STUB_OUTCOME decides what describe-services shows after the update: good, rolled-back or failed.
cat > "$work/bin/aws" <<'STUB'
#!/usr/bin/env bash
echo "aws $*" >> "$STUB_LOG"
case "$1 $2" in
  "ecs describe-task-definition")
    family="$4"
    container="$family"; [[ "$STUB_OUTCOME" == no-container ]] && container=other
    cat <<JSON
{"taskDefinitionArn":"arn:aws:ecs:eu-central-1:1:task-definition/$family:3","family":"$family","revision":3,"status":"ACTIVE",
 "requiresAttributes":[{"name":"x"}],"compatibilities":["FARGATE"],"registeredAt":"2026-01-01","registeredBy":"arn:x",
 "executionRoleArn":"arn:aws:iam::1:role/exec",
 "containerDefinitions":[{"name":"db-init","image":"postgres:17","essential":false},{"name":"$container","image":"old:1"}]}
JSON
    ;;
  "ecs register-task-definition")
    echo "$4" > "$STUB_DIR/registered-$(jq -r .family <<<"$4")"
    echo "arn:aws:ecs:eu-central-1:1:task-definition/$(jq -r .family <<<"$4"):4"
    ;;
  "ecs update-service")
    # --cluster C --service S --task-definition ARN
    echo "$8" > "$STUB_DIR/updated-$6"
    ;;
  "ecs wait") [[ "$STUB_OUTCOME" == timeout ]] && exit 255; exit 0 ;;
  "ecs describe-services")
    svc="$6"
    case "$STUB_OUTCOME" in
      rolled-back) arn="arn:aws:ecs:eu-central-1:1:task-definition/$svc:3"; state=COMPLETED ;;
      failed) arn="$(cat "$STUB_DIR/updated-$svc")"; state=FAILED ;;
      slow) # IN_PROGRESS for the first two looks, then COMPLETED
        arn="$(cat "$STUB_DIR/updated-$svc")"; echo x >> "$STUB_DIR/looks"
        if [[ "$(wc -l < "$STUB_DIR/looks")" -le 2 ]]; then state=IN_PROGRESS; else state=COMPLETED; fi ;;
      stuck) arn="$(cat "$STUB_DIR/updated-$svc")"; state=IN_PROGRESS ;;
      *) arn="$(cat "$STUB_DIR/updated-$svc")"; state=COMPLETED ;;
    esac
    echo "{\"services\":[{\"deployments\":[{\"status\":\"PRIMARY\",\"taskDefinition\":\"$arn\",\"rolloutState\":\"$state\"}]}]}"
    ;;
  *) echo "unexpected aws call: $*" >&2; exit 1 ;;
esac
STUB
chmod +x "$work/bin/aws"

run_deploy() { # outcome, service...
  local outcome="$1"; shift
  : > "$work/log"
  rm -f "$work"/registered-* "$work"/updated-*
  PATH="$work/bin:$PATH" STUB_LOG="$work/log" STUB_DIR="$work" STUB_OUTCOME="$outcome" CLUSTER=auth-service-dev ROLLOUT_POLL_SECONDS=0 ROLLOUT_POLL_ATTEMPTS=5 \
    "$here/deploy-ecs.sh" ghcr.io/owner/auth-service abc123 "$@" > "$work/out" 2>&1
}

if run_deploy good keycloak authz-service admin-ui; then pass "a good rollout succeeds"; else fail "a good rollout failed: $(cat "$work/out")"; fi
order="$(grep 'ecs update-service' "$work/log" | sed 's/.*--service \([^ ]*\).*/\1/' | tr '\n' ' ')"
[[ "$order" == "auth-service-dev-keycloak auth-service-dev-authz-service auth-service-dev-admin-ui " ]] \
  && pass "services are updated in the given order" || fail "wrong update order: $order"
ok=true
for svc in keycloak authz-service admin-ui; do
  grep -q "ecs update-service --cluster auth-service-dev --service auth-service-dev-${svc} --task-definition arn:aws:ecs:eu-central-1:1:task-definition/auth-service-dev-${svc}:4$" "$work/log" || ok=false
done
$ok && pass "each service is updated to its own newly registered task definition" || fail "update-service did not get the new task definition: $(grep update-service "$work/log")"
[[ "$(jq -r '.containerDefinitions[] | select(.name=="auth-service-dev-keycloak").image' "$work/registered-auth-service-dev-keycloak")" == "ghcr.io/owner/auth-service-keycloak:abc123" ]] \
  && pass "the service container gets the new image" || fail "the image was not swapped"
[[ "$(jq -r '.containerDefinitions[] | select(.name=="db-init").image' "$work/registered-auth-service-dev-keycloak")" == "postgres:17" ]] \
  && pass "the db-init container is untouched" || fail "db-init was changed"
jq -e 'has("revision") or has("taskDefinitionArn") or has("status") or has("requiresAttributes") or has("compatibilities") or has("registeredAt") or has("tags")' \
  "$work/registered-auth-service-dev-keycloak" > /dev/null && fail "fields set by ECS or tags were copied" || pass "no ECS-set field and no tags are copied"
grep -q -- '--include' "$work/log" && fail "tags were requested" || pass "tags are not requested"

if run_deploy rolled-back keycloak authz-service; then fail "a rolled-back deployment passed"; else
  grep -q "did not roll out" "$work/out" && pass "a rollback fails the deploy and names the service" || fail "the rollback message is missing"
  grep -q 'update-service.*authz-service' "$work/log" && fail "the next service was updated after a failure" || pass "nothing after the failed service is updated"
fi
if run_deploy slow keycloak; then pass "a rollout still IN_PROGRESS right after the wait is polled until COMPLETED"; else fail "a slow COMPLETED was reported as failed: $(cat "$work/out")"; fi
if run_deploy stuck keycloak; then fail "a rollout that stays IN_PROGRESS passed"; else grep -q "IN_PROGRESS" "$work/out" && pass "a rollout that never completes fails with its state" || fail "the IN_PROGRESS message is missing"; fi
if run_deploy failed keycloak; then fail "a failed rollout passed"; else pass "a failed rollout fails the deploy"; fi
if run_deploy timeout keycloak; then fail "a wait timeout passed"; else grep -q "did not become stable" "$work/out" && pass "a wait timeout fails the deploy" || fail "timeout message missing"; fi
if PATH="$work/bin:$PATH" STUB_LOG="$work/log" STUB_DIR="$work" STUB_OUTCOME=no-container CLUSTER=auth-service-dev "$here/deploy-ecs.sh" ghcr.io/o/a abc keycloak >"$work/out" 2>&1; then
  fail "a missing container passed"
else
  pass "a task definition without the service's container is refused"
fi

# ---------------------------------------------------------------- deployed-checks.sh with a stub curl
# STUB_CASE: good, ui-down, bad-issuer, open-api.
cat > "$work/bin/curl" <<'STUB'
#!/usr/bin/env bash
url="${*: -1}"
want_code=false; for a in "$@"; do [[ "$a" == "%{http_code}" ]] && want_code=true; done
# A refused connection: curl prints 000 for -w and exits 7.
if [[ "$STUB_CASE" == down ]]; then $want_code && printf 000; exit 7; fi
case "$url" in
  */api/me) $want_code && { [[ "$STUB_CASE" == open-api ]] && printf 200 || printf 401; exit 0; } ;;
  */.well-known/openid-configuration)
    issuer="https://dev.example.test/realms/authservice"; [[ "$STUB_CASE" == bad-issuer ]] && issuer="http://localhost:8080/realms/authservice"
    echo "{\"issuer\":\"$issuer\"}"; exit 0 ;;
  *) $want_code && { [[ "$STUB_CASE" == ui-down ]] && printf 503 || printf 200; exit 0; } ;;
esac
exit 22
STUB
chmod +x "$work/bin/curl"

run_checks() { PATH="$work/bin:$PATH" STUB_CASE="$1" "$here/deployed-checks.sh" https://dev.example.test/ > "$work/out" 2>&1; }

if run_checks good; then pass "good wiring passes the three checks"; else fail "good wiring failed: $(cat "$work/out")"; fi
if run_checks ui-down; then fail "a down UI passed"; else grep -q "FAIL admin UI.*expected 200, got 503" "$work/out" && pass "a failing UI check names expected and actual" || fail "UI failure not readable"; fi
if run_checks bad-issuer; then fail "a wrong issuer passed"; else grep -q "FAIL Keycloak issuer.*expected https://dev.example.test/realms/authservice, got http://localhost" "$work/out" && pass "a wrong issuer names expected and actual" || fail "issuer failure not readable"; fi
if run_checks open-api; then fail "an open API passed"; else grep -q "FAIL API without a token.*expected 401, got 200" "$work/out" && pass "an API that answers without a token fails" || fail "API failure not readable"; fi
if run_checks down; then fail "an unreachable environment passed"; else
  grep -q "FAIL admin UI.*expected 200, got no answer$" "$work/out" && ! grep -q "000" "$work/out" \
    && pass "a refused connection is reported as no answer" || fail "connection failure not readable: $(cat "$work/out")"
fi
run_checks open-api >/dev/null || true
grep -q "^ok admin UI" "$work/out" && pass "every check runs even after a failure" || fail "a later check did not run"

if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "All deploy script checks passed."
