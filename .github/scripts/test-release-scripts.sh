#!/usr/bin/env bash
# Self-test of next-release.sh and prepare-patch.sh: builds throwaway repositories and checks every rule.
# Usage: .github/scripts/test-release-scripts.sh
set -uo pipefail

scripts="$(cd "$(dirname "$0")" && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0

new_repo() { # name: a repository with develop on a bare "origin"
  git init -q --bare "$work/$1.git"
  git init -q -b develop "$work/$1"
  cd "$work/$1" || exit 1
  git config user.email test@example.test
  git config user.name test
  git config commit.gpgsign false
  git config tag.gpgsign false
  git remote add origin "$work/$1.git"
  echo base > file.txt
  git add file.txt && git commit -q -m "base"
}

commit_file() { # file, content, message
  echo "$2" > "$1"
  git add "$1" && git commit -q -m "$3"
}

release_branch() { # branch, tag...: cut from the current develop, tag it, push
  local branch="$1"; shift
  git branch -q "$branch" develop
  for tag in "$@"; do git tag "$tag" "$branch"; done
}

push_all() { git push -q origin --all && git push -q origin --tags && git fetch -q origin; }

expect() { # ok|fail, description, command...
  local want="$1" description="$2" output status
  shift 2
  output="$("$@" 2>&1)"
  status=$?
  if { [ "$want" = ok ] && [ "$status" -ne 0 ]; } || { [ "$want" = fail ] && [ "$status" -eq 0 ]; }; then
    echo "FAIL $description: expected $want, got exit $status ($output)"
    failures=$((failures + 1))
  else
    echo "ok   $description ($want)"
  fi
  LAST_OUTPUT="$output"
}

expect_output() { # description, text that must appear in LAST_OUTPUT
  if grep -qF -- "$2" <<< "$LAST_OUTPUT"; then
    echo "ok   $1 ($2)"
  else
    echo "FAIL $1: expected '$2' in: $LAST_OUTPUT"
    failures=$((failures + 1))
  fi
}

# ---------------------------------------------------------------- no release yet
new_repo first && push_all
expect ok   "first minor"   "$scripts/next-release.sh" minor
expect_output "first minor version" "version=0.1.0"
expect_output "first minor branch" "branch=release/0.1"
expect_output "first minor base" "base_ref=refs/remotes/origin/develop"
expect ok   "first major"   "$scripts/next-release.sh" major
expect_output "first major version" "version=1.0.0"
expect fail "patch with no release branch" "$scripts/next-release.sh" patch
expect fail "unknown bump"  "$scripts/next-release.sh" huge
expect fail "empty bump"    "$scripts/next-release.sh" ""

# ---------------------------------------------------------------- releases exist
new_repo versions
release_branch release/1.2 v1.2.0 v1.2.1
release_branch release/1.3 v1.3.0
git tag v1.2.3-rc1 develop    # not a version tag: ignored
git tag v01.2.0 develop       # leading zero: ignored
push_all
expect ok   "next minor" "$scripts/next-release.sh" minor
expect_output "next minor version" "version=1.4.0"
expect_output "next minor creates the branch" "create_branch=true"
expect ok   "next major" "$scripts/next-release.sh" major
expect_output "next major version" "version=2.0.0"
expect_output "next major branch" "branch=release/2.0"
expect ok   "patch of the highest line" "$scripts/next-release.sh" patch
expect_output "patch version" "version=1.3.1"
expect_output "patch base" "base_ref=refs/remotes/origin/release/1.3"
expect_output "patch does not create the branch" "create_branch=false"
expect ok   "patch of a chosen line" "$scripts/next-release.sh" patch release/1.2
expect_output "chosen line version" "version=1.2.2"
expect fail "patch of a missing line" "$scripts/next-release.sh" patch release/9.9
expect fail "patch of a wrong branch name" "$scripts/next-release.sh" patch main
expect fail "patch of a path-like branch" "$scripts/next-release.sh" patch "release/1.2/../1.3"

# ---------------------------------------------------------------- a branch without its tag
git branch -q release/1.4 develop && git push -q origin release/1.4 && git fetch -q origin
expect fail "minor when the branch already exists" "$scripts/next-release.sh" minor
expect fail "patch of a branch that was never released" "$scripts/next-release.sh" patch release/1.4

# ---------------------------------------------------------------- prepare-patch
new_repo patch
git branch -q release/1.0 develop && git tag v1.0.0 release/1.0
commit_file a.txt a "fix a on develop";   fix_a="$(git rev-parse HEAD)"
commit_file b.txt b "fix b on develop";   fix_b="$(git rev-parse HEAD)"
git checkout -q -b feature develop && commit_file c.txt c "feature c"
git checkout -q develop && git merge -q --no-ff -m "Merge pull request #1" feature; merge_pr="$(git rev-parse HEAD)"
git checkout -q -b side develop~3 && commit_file side.txt side "never merged"; side="$(git rev-parse HEAD)"
git checkout -q develop
git checkout -q release/1.0 && commit_file conflict.txt release "release only" && git checkout -q develop
commit_file conflict.txt develop "develop version of the same file"; conflicting="$(git rev-parse HEAD)"
push_all
git push -q origin side && git fetch -q origin
git checkout -q develop

expect ok   "pick two fixes in order" "$scripts/prepare-patch.sh" refs/remotes/origin/release/1.0 "$fix_a" "$fix_b"
[ -f a.txt ] && [ -f b.txt ] && echo "ok   both fixes are in the tree" || { echo "FAIL fixes missing"; failures=$((failures + 1)); }
[ -z "$(git ls-tree --name-only HEAD | grep -x c.txt)" ] && echo "ok   other develop work is not included" || { echo "FAIL c.txt leaked"; failures=$((failures + 1)); }
expect ok   "pick a merged pull request" "$scripts/prepare-patch.sh" refs/remotes/origin/release/1.0 "$merge_pr"
[ -f c.txt ] && echo "ok   the merge brought the feature change" || { echo "FAIL merge not applied"; failures=$((failures + 1)); }
expect fail "no commits"                "$scripts/prepare-patch.sh" refs/remotes/origin/release/1.0
expect fail "a commit not on develop"   "$scripts/prepare-patch.sh" refs/remotes/origin/release/1.0 "$side"
expect fail "a commit that conflicts"   "$scripts/prepare-patch.sh" refs/remotes/origin/release/1.0 "$conflicting"
expect fail "a commit already in the branch" "$scripts/prepare-patch.sh" refs/remotes/origin/release/1.0 "$(git rev-parse release/1.0)"
expect fail "not a commit id"           "$scripts/prepare-patch.sh" refs/remotes/origin/release/1.0 "HEAD; rm -rf /"
expect fail "an unknown commit"         "$scripts/prepare-patch.sh" refs/remotes/origin/release/1.0 "deadbeef"
expect fail "an unknown branch"         "$scripts/prepare-patch.sh" refs/remotes/origin/release/7.7 "$fix_a"

[ "$failures" -eq 0 ] || { echo "$failures check(s) failed"; exit 1; }
echo "All release script rules hold."
