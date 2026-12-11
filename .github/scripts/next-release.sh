#!/usr/bin/env bash
# Works out the next release from the chosen bump and the existing tags and release branches.
# Usage: .github/scripts/next-release.sh <major|minor|patch> [release/MAJOR.MINOR]
#   major, minor: the next version after the highest tag vMAJOR.MINOR.PATCH; the release branch release/MAJOR.MINOR is
#                 new and will be cut from develop. With no tag yet the base is 0.0.0 (minor gives 0.1.0, major 1.0.0).
#   patch:        the next patch of an existing release branch, the given one or else the highest; its commits come
#                 from develop through prepare-patch.sh.
# Prints KEY=value lines (version, branch, base_ref, create_branch) that can be appended to $GITHUB_OUTPUT, and exits 1
# with the rule that broke otherwise. The remote is "origin" unless RELEASE_REMOTE says otherwise (the self-test does).
set -uo pipefail

bump="${1:-}"
line="${2:-}"
remote="${RELEASE_REMOTE:-origin}"
semver='^v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$'

fail() { echo "Rule broken: $*" >&2; exit 1; }

case "$bump" in
  major|minor|patch) ;;
  *) fail "the bump '$bump' is not one of major, minor, patch." ;;
esac
git rev-parse --verify --quiet "refs/remotes/$remote/develop" > /dev/null || fail "develop does not exist on $remote."

# The highest version tag (strict vMAJOR.MINOR.PATCH only), or empty.
highest_tag() { # optional prefix such as v1.2.
  git tag --list "${1:-v}*" | grep -E "$semver" | sort -V | tail -n 1
}

branch_exists() { git rev-parse --verify --quiet "refs/remotes/$remote/$1" > /dev/null; }

if [ "$bump" = patch ]; then
  if [ -z "$line" ]; then
    line="$(git for-each-ref --format='%(refname:strip=3)' "refs/remotes/$remote/release/" |
      grep -E '^release/[0-9]+\.[0-9]+$' | sort -V | tail -n 1)"
    [ -n "$line" ] || fail "there is no release branch to patch; cut one with a major or minor release first."
  fi
  [[ "$line" =~ ^release/([0-9]+)\.([0-9]+)$ ]] || fail "'$line' is not a release branch of the form release/MAJOR.MINOR."
  branch_exists "$line" || fail "the release branch '$line' does not exist on $remote."
  last="$(highest_tag "v${BASH_REMATCH[1]}.${BASH_REMATCH[2]}.")"
  [ -n "$last" ] || fail "the branch '$line' has no release tag, so it was never released; delete it or release it again."
  [[ "$last" =~ $semver ]]
  version="${BASH_REMATCH[1]}.${BASH_REMATCH[2]}.$((BASH_REMATCH[3] + 1))"
  branch="$line"
  base_ref="refs/remotes/$remote/$line"
  create_branch=false
else
  major=0; minor=0
  last="$(highest_tag)"
  if [ -n "$last" ]; then
    [[ "$last" =~ $semver ]]
    major="${BASH_REMATCH[1]}"; minor="${BASH_REMATCH[2]}"
  fi
  if [ "$bump" = major ]; then
    version="$((major + 1)).0.0"
    branch="release/$((major + 1)).0"
  else
    version="$major.$((minor + 1)).0"
    branch="release/$major.$((minor + 1))"
  fi
  branch_exists "$branch" && fail "the release branch '$branch' already exists on $remote without a $bump release tag; delete it or release it again."
  base_ref="refs/remotes/$remote/develop"
  create_branch=true
fi

git rev-parse --verify --quiet "refs/tags/v$version" > /dev/null && fail "the tag v$version already exists."

echo "version=$version"
echo "branch=$branch"
echo "base_ref=$base_ref"
echo "create_branch=$create_branch"
