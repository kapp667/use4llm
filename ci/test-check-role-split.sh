#!/usr/bin/env bash
# Test ci/check-role-split.sh on small repositories built here. Upstream main holds
#   base - X (changes src/main and src/test) - Y (the same, and flips crlf.txt from CRLF to LF)
# and the fork holds base. A `git cherry-pick -x` of X passes: the role split skips a commit
# whose "(cherry picked from commit X)" line names an ancestor of upstream main and whose patch-id
# equals that of X. A forged line, naming no commit, a commit of the fork only, or an upstream
# commit whose diff differs, does not skip. A pick of Y still fails on its
# line endings. When upstream cannot be fetched, a pick fails with exit status 2, and a commit
# with no such line never fetches upstream.
# Usage: ci/test-check-role-split.sh [<script>]   (default: ci/check-role-split.sh)
# Prints one PASS or FAIL line per case, then ROLE SPLIT TEST OK, or exits 1.
set -euo pipefail

script="$(realpath "${1:-$(dirname "${BASH_SOURCE[0]}")/check-role-split.sh}")"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
export GIT_AUTHOR_NAME=test GIT_AUTHOR_EMAIL=test@example.invalid
export GIT_COMMITTER_NAME=test GIT_COMMITTER_EMAIL=test@example.invalid
bad=0

up="$work/upstream"
git init -q -b main "$up"
mkdir -p "$up/src/main" "$up/src/test"
printf 'a\r\nb\r\n' > "$up/crlf.txt"
echo a > "$up/src/main/A.java"
echo a > "$up/src/test/ATest.java"
git -C "$up" add -A
git -C "$up" commit -q -m base
base="$(git -C "$up" rev-parse HEAD)"
echo x >> "$up/src/main/A.java"
echo x >> "$up/src/test/ATest.java"
git -C "$up" commit -q -am X
x="$(git -C "$up" rev-parse HEAD)"
printf 'a\nb\n' > "$up/crlf.txt"
echo y > "$up/src/main/B.java"
echo y > "$up/src/test/BTest.java"
git -C "$up" add -A
git -C "$up" commit -q -m Y
y="$(git -C "$up" rev-parse HEAD)"

fork="$work/fork"
git clone -q "$up" "$fork"
git -C "$fork" reset -q --hard "$base"
mkdir "$fork/ci"
cp "$script" "$fork/ci/check-role-split.sh"

# Starts a fresh branch of the fork at base.
branch() { git -C "$fork" checkout -q -B "$1" "$base"; }
# Commits a change to production code and tests with the given message.
both() { echo "$1" >> "$fork/src/main/A.java"; echo "$1" >> "$fork/src/test/ATest.java"; git -C "$fork" commit -q -am "$2"; }
# Runs the script in the fork on base..HEAD with upstream at the given place; sets out and status.
run() {
	status=0
	out="$(UPSTREAM_URL="$1" UPSTREAM_BRANCH=main bash "$fork/ci/check-role-split.sh" "$base" HEAD 2>&1)" || status=$?
}
check() { if [ "$2" = "$3" ]; then echo "PASS $1"; else printf 'FAIL %s\n  want: %s\n  got:  %s\n' "$1" "$3" "$2"; bad=1; fi; }
has() { grep -cF -- "$1" <<< "$out" || true; }

branch pick
git -C "$fork" cherry-pick -x "$x" > /dev/null
run "$up"
check "upstream pick: skips the production and test rule" "$status $(has 'ROLE SPLIT OK')" "0 1"

run "$work/missing"
check "upstream pick, upstream unreachable: fails, never skips" "$status $(has 'ROLE SPLIT OK')" "2 0"

branch forged-hash
both f "forged pick

(cherry picked from commit 0123456789abcdef0123456789abcdef01234567)"
run "$up"
check "forged line naming no commit: fails" "$status $(has 'changes both production code and tests')" "1 1"

branch forged-fork
echo f > "$fork/doc.txt"
git -C "$fork" add doc.txt
git -C "$fork" commit -q -m "a fork commit"
own="$(git -C "$fork" rev-parse HEAD)"
both g "forged pick of a fork commit

(cherry picked from commit $own)"
run "$up"
check "forged line naming a fork commit: fails" "$status $(has 'changes both production code and tests')" "1 1"

branch forged-upstream
both h "forged pick of an upstream commit

(cherry picked from commit $x)"
run "$up"
check "forged line naming an upstream commit with another diff: fails" \
	"$status $(has 'changes both production code and tests')" "1 1"

branch pick-crlf
git -C "$fork" cherry-pick -x "$y" > /dev/null
run "$up"
check "upstream pick that flips line endings: fails on them only" \
	"$status $(has 'flips the line endings of crlf.txt') $(has 'changes both production code and tests')" "1 1 0"

branch plain
both p "plain change"
run "$work/missing"
check "commit with no pick line: fails as before, without fetching upstream" \
	"$status $(has 'changes both production code and tests')" "1 1"

[ "$bad" -eq 0 ] || exit 1
echo "ROLE SPLIT TEST OK"
