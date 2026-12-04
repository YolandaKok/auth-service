#!/usr/bin/env bash
# Downloads what Maven needs (the Maven distribution through the wrapper, the parent POM, plugins, annotation processors and
# dependencies) with retries, so a rate limit from Maven Central (HTTP 429) does not fail a pull request. The build that
# follows then runs once, from the local repository, so a real test failure is never retried or hidden.
# Usage: .github/scripts/maven-warm-up.sh [extra Maven arguments, for example -Psmoke]
set -uo pipefail

attempts=5
for attempt in $(seq 1 "$attempts"); do
  if ./mvnw -B -q "$@" dependency:go-offline test-compile -DskipTests; then
    exit 0
  fi
  if [ "$attempt" -lt "$attempts" ]; then
    wait=$((attempt * 30))
    echo "Maven download failed (attempt $attempt of $attempts); retrying in ${wait}s" >&2
    sleep "$wait"
  fi
done
echo "Maven download failed after $attempts attempts" >&2
exit 1
