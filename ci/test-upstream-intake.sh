#!/usr/bin/env bash
# Test ci/upstream-intake.sh on small repositories built here. Upstream main holds
#   A (the mark) - B - M (merge of side branch C) - D
# and the fork holds A with the script and the mark. The script must list exactly B, C and D,
# oldest first, each with the file it touches, leave the merge M out, list nothing when the mark
# is the tip, and refuse a mark that is not an ancestor of the tip. Its pick mode must take an
# upstream commit S by `git cherry-pick -x` and strip the session trailer and the session links
# from its message, keeping the rest, so that ci/hygiene.sh passes on the pick.
# Usage: ci/test-upstream-intake.sh [<script>]   (default: ci/upstream-intake.sh)
# Prints one PASS or FAIL line per case, then UPSTREAM INTAKE TEST OK, or exits 1.
set -euo pipefail
# Under Bazel the JDK and Python of the build come first on PATH (build/junit/tool_path.sh).
# shellcheck source=/dev/null
[ -z "${JUNIT_TOOLS:-}" ] || . "$TEST_SRCDIR/_main/build/junit/tool_path.sh"

script="$(realpath "${1:-$(dirname "${BASH_SOURCE[0]}")/upstream-intake.sh}")"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
export GIT_AUTHOR_NAME=test GIT_AUTHOR_EMAIL=test@example.invalid
export GIT_COMMITTER_NAME=test GIT_COMMITTER_EMAIL=test@example.invalid
bad=0

commit() { echo "$2" > "$1/$2.txt"; git -C "$1" add "$2.txt"; git -C "$1" commit -q -m "$2"; }

up="$work/upstream"
git init -q -b main "$up"
commit "$up" A
git -C "$up" checkout -q -b side
commit "$up" C
git -C "$up" checkout -q main
commit "$up" B
git -C "$up" merge -q --no-ff -m M side
commit "$up" D
mark="$(git -C "$up" rev-parse main~3)"
tip="$(git -C "$up" rev-parse main)"
git -C "$up" checkout -q --orphan other
commit "$up" X
stranger="$(git -C "$up" rev-parse HEAD)"
git -C "$up" checkout -q main
git -C "$up" checkout -q -b picks
link="https://claude.ai/code/""session_0123abcDEF"
echo S > "$up/S.txt"
git -C "$up" add S.txt
git -C "$up" commit -q -F - <<MSG
Add the S feature (#145)

Body line explaining S.
Notes are in $link today.

Co-Authored-By: Claude <noreply@anthropic.com>
Claude-Session: $link
MSG
picked="$(git -C "$up" rev-parse HEAD)"
git -C "$up" checkout -q main

fork="$work/fork"
git clone -q "$up" "$fork"
git -C "$fork" reset -q --hard "$mark"
mkdir "$fork/ci"
cp "$script" "$fork/ci/upstream-intake.sh"
cp "$(dirname "$script")/hygiene.sh" "$(dirname "$script")/leak.pattern" "$fork/ci/"

# Runs the script in the fork with the given mark; sets out and status.
run() {
	echo "$1" > "$fork/ci/upstream-intake-mark"
	status=0
	out="$(bash "$fork/ci/upstream-intake.sh" "$up" main 2> "$work/err")" || status=$?
}
check() { if [ "$2" = "$3" ]; then echo "PASS $1"; else printf 'FAIL %s\n  want: %s\n  got:  %s\n' "$1" "$3" "$2"; bad=1; fi; }
subjects() { sed -n 's/^[0-9a-f]\{40\} //p' <<< "$out" | tr '\n' ' '; }

run "$mark"
check "new commits: exit status" "$status" 0
check "new commits: range line" "$(head -n1 <<< "$out")" "range $mark..$tip"
listed="$(subjects)"
first_two="$(cut -d' ' -f1,2 <<< "$listed" | tr ' ' '\n' | sort | tr '\n' ' ')"
check "new commits: exactly B, C and D, merge left out" "$(wc -w <<< "$listed") $first_two$(cut -d' ' -f3 <<< "$listed")" "3 B C D"
check "new commits: files of each commit" "$(grep -c $'^\tA\t[BCD].txt$' <<< "$out") $(grep -c $'^\t' <<< "$out")" "3 3"

run "$tip"
check "mark at the tip: exit status and output" "$status $out" "0 range $tip..$tip"

run "$stranger"
check "mark not an ancestor: exit status and output" "$status ${out:-empty}" "1 empty"
check "mark not an ancestor: message" "$(grep -c 'is not an ancestor' "$work/err")" 1

status=0
bash "$fork/ci/upstream-intake.sh" pick "$picked" > /dev/null 2>&1 || status=$?
msg="$(git -C "$fork" show -s --format=%B HEAD)"
check "pick: exit status" "$status" 0
check "pick: no session trailer and no session link" \
	"$(grep -ciE '^claude-session:|claude\.ai/code/session' <<< "$msg" || true)" 0
check "pick: subject, body and cherry-picked line kept" \
	"$(head -n1 <<< "$msg") $(grep -cx 'Body line explaining S.' <<< "$msg") $(grep -cx 'Notes are in  today.' <<< "$msg") $(grep -cx "(cherry picked from commit $picked)" <<< "$msg")" \
	"Add the S feature (#145) 1 1 1"
status=0
out="$(bash "$fork/ci/hygiene.sh" "$mark..HEAD" 2>&1)" || status=$?
check "pick: hygiene passes" "$status $(grep -c '^HYGIENE:' <<< "$out" || true)" "0 0"

[ "$bad" -eq 0 ] || exit 1
echo "UPSTREAM INTAKE TEST OK"
