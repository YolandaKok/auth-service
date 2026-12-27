#!/usr/bin/env bash
# Turns the JSON of `aws ecs describe-services` (standard input) into Markdown for the run summary: each service's running and
# desired tasks, each deployment with its rollout state and the reason ECS gives, and the newest service events.
set -euo pipefail

# Text from ECS goes into a table cell or a list item: a pipe or a line break would break the table.
jq -r '
  def cell: tostring | gsub("[|]"; "/") | gsub("[\r\n]+"; " ");
  "| Service | Running / desired | Deployment | Task definition | Rollout | Reason |",
  "| --- | --- | --- | --- | --- | --- |",
  (.services[]
    | . as $service
    | .deployments[]
    | "| \($service.serviceName | cell) | \($service.runningCount) / \($service.desiredCount) | \(.status | cell) | \(.taskDefinition // "-" | split("/")[-1] | cell) | \(.rolloutState // "-" | cell) | \(.rolloutStateReason // "-" | cell) |"),
  (if (.failures | length) > 0 then "", "Not found: " + ([.failures[].arn | cell] | join(", ")) else empty end),
  "",
  "Latest events:",
  (.services[] | . as $service | .events[:3][] | "- \($service.serviceName | cell): \(.message | cell)")
'
