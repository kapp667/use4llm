#!/usr/bin/env bash
# Test ci/upstream-intake.sh on small repositories built here. Upstream main holds
#   A (the mark) - B - M (merge of side branch C) - D
# and the fork holds A with the script and the mark. The script must list exactly B, C and D,
# oldest first, each with the file it touches, leave the merge M out, list nothing when the mark
# is the tip, and refuse a mark that is not an ancestor of the tip. Its pick mode must take an
# upstream commit S by `git cherry-pick -x` and strip the session trailer and the session links
# from its message, keeping the rest, so that ci/hygiene.sh passes on the pick.
# An upstream commit that changes a pom.xml the fork deleted (the real change of upstream 4561feb5 to
# use-core/pom.xml) must reach the upstream_pom row of build/model.toml through `import-pom`. When import-pom
# refuses, the POM stays deleted and upstream-pom-sync reports it. When a resolution drops the change,
# upstream-pom-sync reports that. Any other conflict stops the pick with exit 1.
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

# Upstream POM changes. The fixtures are the use-core/pom.xml blobs before and after upstream 4561feb5.
fx="$(dirname "$script")/test-upstream-intake"
pom=use-core/pom.xml
v1="$(git hash-object "$fx/use-core.before.xml.in")"
v2="$(git hash-object "$fx/use-core.after.xml.in")"
sync_cmd=(python3 "$(dirname "$script")/upstream-pom-sync.py")

# A fork whose main has no use-core/pom.xml, and an upstream branch `up` (parent P, then U) that changes it.
# Sets pomfork, P, U and base (the head of the fork before any pick).
new_pom_fork() {
	pomfork="$(mktemp -d -p "$work")"
	git init -q -b main "$pomfork"
	mkdir -p "$pomfork/ci" "$pomfork/build" "$pomfork/use-core"
	cp "$script" "$pomfork/ci/upstream-intake.sh"
	echo base > "$pomfork/use-core/F.java"
	git -C "$pomfork" add -A
	git -C "$pomfork" commit -q -m "fork base"
	git -C "$pomfork" checkout -q -b up
	cp "$fx/use-core.before.xml.in" "$pomfork/$pom"
	git -C "$pomfork" add -A
	git -C "$pomfork" commit -q -m "P"
	P="$(git -C "$pomfork" rev-parse HEAD)"
	cp "$fx/use-core.after.xml.in" "$pomfork/$pom"
	echo upstream >> "$pomfork/use-core/F.java"
	git -C "$pomfork" commit -q -am "Do not ship the EPL-2.0 JDT null annotations"
	U="$(git -C "$pomfork" rev-parse HEAD)"
	git -C "$pomfork" checkout -q main
	printf '[upstream_pom]\n"%s" = "%s"\n' "$pom" "$v1" > "$pomfork/build/model.toml"
	git -C "$pomfork" add -A
	git -C "$pomfork" commit -q -m "model row"
	base="$(git -C "$pomfork" rev-parse HEAD)"
}
# pick_in_pomfork <buildgen> <commit>: runs the pick in pomfork and sets status and err.
pick_in_pomfork() {
	status=0
	BUILDGEN="$1" bash "$pomfork/ci/upstream-intake.sh" pick "$2" > /dev/null 2> "$work/err" || status=$?
	err="$(cat "$work/err")"
}
head_has() { git -C "$pomfork" cat-file -e "HEAD:$1" 2> /dev/null && echo yes || echo no; }
row() { git -C "$pomfork" show HEAD:build/model.toml | sed -n "s|^\"$pom\" = \"\(.*\)\"\$|\1|p"; }
# sync <range> sets status, out and err.
sync() {
	status=0
	(cd "$pomfork" && BUILD_WORKSPACE_DIRECTORY="$pomfork" "${sync_cmd[@]}" "$1") > "$work/sync.out" 2> "$work/sync.err" || status=$?
	out="$(cat "$work/sync.out")"
	err="$(cat "$work/sync.err")"
}

cat > "$work/buildgen-ok" <<'STUB'
#!/usr/bin/env bash
# Stands for `buildgen import-pom <pom path> <blob>`: records its arguments and moves the row of the table.
echo "$*" >> "$ARGS"
sed -i "s|^\"$2\" = .*|\"$2\" = \"$3\"|" build/model.toml
git add -A
STUB
cat > "$work/buildgen-refuse" <<'STUB'
#!/usr/bin/env bash
echo "buildgen: refused: $2 /project/build[1]/plugins[1]/plugin[5]/version[1]: outside the closed mapping list" >&2
exit 2
STUB
chmod +x "$work/buildgen-ok" "$work/buildgen-refuse"
export ARGS="$work/args"

# The replay of the real change: the POM stays deleted, the model row moves, the rest of the commit is taken.
new_pom_fork
: > "$ARGS"
pick_in_pomfork "$work/buildgen-ok" "$U"
check "pom pick: exit status" "$status" 0
check "pom pick: import-pom got the POM path and the new blob" "$(cat "$ARGS")" "import-pom $pom $v2"
check "pom pick: the POM stays deleted, the source change is taken" \
	"$(head_has "$pom") $(git -C "$pomfork" show HEAD:use-core/F.java | grep -c '^upstream$')" "no 1"
check "pom pick: the cherry-picked line is kept" \
	"$(git -C "$pomfork" show -s --format=%B HEAD | grep -cx "(cherry picked from commit $U)")" 1
check "pom pick: the row moved to the new blob" "$(row)" "$v2"
check "pom pick: nothing is left unmerged or uncommitted" "$(git -C "$pomfork" status --porcelain | wc -l)" 0
sync "$base..HEAD"
check "sync: a pick whose row holds the new blob passes" "$status $out" "0 UPSTREAM POM SYNC OK (1 POM changes)"

# import-pom refuses: the pick still ends, the POM stays deleted, the row is as it was, and the message names the commit.
new_pom_fork
pick_in_pomfork "$work/buildgen-refuse" "$U"
check "refused import: exit status" "$status" 0
check "refused import: message" \
	"$(grep -cxF "upstream-intake: import-pom refused the upstream change to $pom in $U; upstream_pom_sync fails until the model maps it" <<< "$err")" 1
check "refused import: POM deleted, row unchanged" "$(head_has "$pom") $(row)" "no $v1"
sync "$base..HEAD"
check "refused import: upstream_pom_sync fails" "$status" 1

# The planted fault: the conflict resolved with `git rm` and the change dropped.
new_pom_fork
git -C "$pomfork" cherry-pick -x "$U" > /dev/null 2>&1 || true
git -C "$pomfork" rm -q "$pom"
git -C "$pomfork" -c core.editor=true cherry-pick --continue > /dev/null 2>&1
c="$(git -C "$pomfork" rev-parse HEAD)"
sync "$base..HEAD"
check "planted git rm: exit status" "$status" 1
check "planted git rm: the dropped change is named" "$err$out" \
	"upstream_pom_sync: ${c:0:12} picks ${U:0:12}, which changes $pom to blob $v2, but build/model.toml at ${c:0:12} records $v1: the upstream POM change was dropped"

# A conflict in a source file stops the pick.
new_pom_fork
git -C "$pomfork" checkout -q -b up2 "$P"
echo upstream2 >> "$pomfork/use-core/F.java"
git -C "$pomfork" commit -q -am "V: edit a source"
V="$(git -C "$pomfork" rev-parse HEAD)"
git -C "$pomfork" checkout -q main
echo fork >> "$pomfork/use-core/F.java"
git -C "$pomfork" commit -q -am "fork edits the source"
pick_in_pomfork "$work/buildgen-ok" "$V"
check "conflict in a source file: exit status" "$status" 1
git -C "$pomfork" cherry-pick --abort 2> /dev/null || true

# The fork modified the POM and upstream deleted it: the script does not resolve that.
new_pom_fork
git -C "$pomfork" checkout -q -b up3 "$P"
git -C "$pomfork" rm -q "$pom"
git -C "$pomfork" commit -q -m "D: delete the pom"
D="$(git -C "$pomfork" rev-parse HEAD)"
git -C "$pomfork" checkout -q main
echo fork-owned > "$pomfork/$pom"
git -C "$pomfork" add -A
git -C "$pomfork" commit -q -m "fork adds a pom"
pick_in_pomfork "$work/buildgen-ok" "$D"
check "modify/delete the other way: exit status" "$status" 1
git -C "$pomfork" cherry-pick --abort 2> /dev/null || true

# upstream_pom_sync when upstream must be read, and on a range with no pick.
new_pom_fork
git -C "$pomfork" commit -q --allow-empty -F - <<MSG
Take an upstream change

(cherry picked from commit aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa)
MSG
status=0
(cd "$pomfork" && UPSTREAM_URL=file:///nonexistent BUILD_WORKSPACE_DIRECTORY="$pomfork" "${sync_cmd[@]}" "$base..HEAD") > /dev/null 2> "$work/err" || status=$?
check "sync: the upstream commit is unreadable" "$status $(cat "$work/err")" "2 upstream_pom_sync: cannot fetch file:///nonexistent main to read aaaaaaaaaaaa"

# A pick line that names a fork-local commit (`cherry-pick -x` from a local branch): the commit is in neither the
# fork nor upstream main, so it is not an upstream pick and is skipped.
new_pom_fork
git -C "$pomfork" commit -q --allow-empty -F - <<MSG
Take a fork commit

(cherry picked from commit bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb)
MSG
c="$(git -C "$pomfork" rev-parse HEAD)"
status=0
(cd "$pomfork" && UPSTREAM_URL="$up" BUILD_WORKSPACE_DIRECTORY="$pomfork" "${sync_cmd[@]}" "$base..HEAD") > "$work/sync.out" 2> "$work/sync.err" || status=$?
check "sync: a pick line naming a fork commit is skipped" "$status $(cat "$work/sync.out" "$work/sync.err")" \
	"0 upstream_pom_sync: ${c:0:12} names bbbbbbbbbbbb, which is not a commit of the fork or of upstream main: not an upstream pick, skipped
UPSTREAM POM SYNC OK (0 POM changes)"

new_pom_fork
git -C "$pomfork" commit -q --allow-empty -m "A plain commit"
sync "$base..HEAD"
check "sync: a range with no pick" "$status $out" "0 UPSTREAM POM SYNC OK (0 POM changes)"

[ "$bad" -eq 0 ] || exit 1
echo "UPSTREAM INTAKE TEST OK"
