#!/usr/bin/env bash
# Moves the ECS services of one environment to new images: for each service, in the order given, it copies the latest task
# definition revision of the family, swaps the image of the container named like the ECS service (the full name, for example
# auth-service-dev-keycloak), registers the copy, updates the service and waits until the deployment is stable. A rollout that ECS rolled back counts as a failure.
#
# Usage: deploy-ecs.sh <image-prefix> <tag> <service>...
#   image-prefix  for example ghcr.io/owner/auth-service; the image of <service> is <image-prefix>-<service>:<tag>
# Environment: CLUSTER (for example auth-service-dev; services and families are <CLUSTER>-<service>), AWS_REGION (read by the aws CLI).
# Only the container named like the ECS service changes (never an init container such as db-init); tags are not copied.
set -euo pipefail

if (($# < 3)); then
  echo "Usage: $0 <image-prefix> <tag> <service>..." >&2
  exit 2
fi
: "${CLUSTER:?CLUSTER is required}"
prefix="$1"
tag="$2"
shift 2

for service in "$@"; do
  name="${CLUSTER}-${service}"
  image="${prefix}-${service}:${tag}"
  echo "== ${name}: ${image}"

  current="$(aws ecs describe-task-definition --task-definition "$name" --query taskDefinition --output json)"
  # Fields that ECS sets itself are not accepted by register-task-definition.
  next="$(jq --arg container "$name" --arg image "$image" '
    if any(.containerDefinitions[]; .name == $container) then
      del(.taskDefinitionArn, .revision, .status, .requiresAttributes, .compatibilities, .registeredAt, .registeredBy, .deregisteredAt)
      | .containerDefinitions |= map(if .name == $container then .image = $image else . end)
    else
      error("no container named \($container) in the task definition")
    end' <<<"$current")"

  arn="$(aws ecs register-task-definition --cli-input-json "$next" --query taskDefinition.taskDefinitionArn --output text)"
  echo "registered ${arn}"

  aws ecs update-service --cluster "$CLUSTER" --service "$name" --task-definition "$arn" >/dev/null
  if ! aws ecs wait services-stable --cluster "$CLUSTER" --services "$name"; then
    echo "::error::${name} did not become stable in time."
    exit 1
  fi

  # The wait also ends when the circuit breaker rolled back to the old revision, so look at what the service runs now. ECS marks
  # the rollout COMPLETED a little after the service is stable, so IN_PROGRESS is polled for a while before it counts as failed.
  attempts="${ROLLOUT_POLL_ATTEMPTS:-36}"
  interval="${ROLLOUT_POLL_SECONDS:-10}"
  result=""
  for ((attempt = 1; attempt <= attempts; attempt++)); do
    result="$(aws ecs describe-services --cluster "$CLUSTER" --services "$name" --output json |
      jq -r --arg arn "$arn" '.services[0].deployments[] | select(.status == "PRIMARY") | "\(.taskDefinition) \(.rolloutState // "COMPLETED")"')"
    [[ "$result" == "$arn IN_PROGRESS" ]] || break
    sleep "$interval"
  done
  if [[ "$result" != "$arn COMPLETED" ]]; then
    echo "::error::${name} did not roll out ${arn}: ${result:-no primary deployment}."
    exit 1
  fi
  echo "${name} is stable on ${arn}"
done
