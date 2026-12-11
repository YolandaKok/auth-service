#!/usr/bin/env bash
# Builds the content of a patch release: starts from the tip of a release branch and cherry-picks commits that are
# already on develop (fixes land there by pull request), in the order given. A merge commit (a merged pull request) is
# picked as its first-parent change. Prints the resulting commit as `sha=<commit>`; the working tree is left on it.
# Usage: .github/scripts/prepare-patch.sh <release-branch-ref> <commit>...
# The remote is "origin" unless RELEASE_REMOTE says otherwise. Exits 1 with the rule that broke otherwise.
set -uo pipefail

base_ref="${1:-}"
shift || true
remote="${RELEASE_REMOTE:-origin}"

fail() { echo "Rule broken: $*" >&2; exit 1; }

[ -n "$base_ref" ] || fail "no release branch given."
[ "$#" -gt 0 ] || fail "a patch release needs at least one commit from develop."
git rev-parse --verify --quiet "refs/remotes/$remote/develop" > /dev/null || fail "develop does not exist on $remote."

git config user.name > /dev/null || git config user.name "github-actions[bot]"
git config user.email > /dev/null || git config user.email "41898282+github-actions[bot]@users.noreply.github.com"
git checkout -q --detach "$base_ref" || fail "cannot check out '$base_ref'."

for given in "$@"; do
  [[ "$given" =~ ^[0-9a-fA-F]{7,40}$ ]] || fail "'$given' is not a commit id."
  commit="$(git rev-parse --verify --quiet "$given^{commit}")" || fail "the commit '$given' does not exist."
  git merge-base --is-ancestor "$commit" "refs/remotes/$remote/develop" || fail "the commit '$given' is not on develop."
  git merge-base --is-ancestor "$commit" HEAD && fail "the commit '$given' is already part of the release branch."
  mainline=()
  [ "$(git rev-list --parents -n 1 "$commit" | wc -w)" -gt 2 ] && mainline=(-m 1)
  if ! git cherry-pick -x ${mainline[@]+"${mainline[@]}"} "$commit" > /dev/null; then
    git cherry-pick --abort > /dev/null 2>&1
    fail "the commit '$given' does not apply cleanly to the release branch; fix it on develop or cherry-pick it by hand."
  fi
done

echo "sha=$(git rev-parse HEAD)"
