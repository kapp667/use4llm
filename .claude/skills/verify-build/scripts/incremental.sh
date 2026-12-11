#!/usr/bin/env bash
# Checks that the build of use-core skips only work whose inputs did not change: a rerun is fast and
# still true. It is a driver of the verify-build skill. CI does not run it.
#
# Usage: incremental.sh <checkout> [log dir]
# Output: one PASS or FAIL line per claim, then "incremental: ALL PASS" (exit 0) or
#         "incremental: SOME FAIL" (exit 1). A missing input or a scratch build that fails to start
#         prints "REFUSE: <reason>" and exits 2, so that a broken setup never reads as a pass.
# Writes: nothing in <checkout>. It builds a scratch copy of the checkout's tracked and untracked
#         files, without any target/ folder, and removes the copy on exit. Maven logs go to the log
#         dir (default: a new folder under $TMPDIR, printed on the last line).
# Needs:  offline Maven (./mvnw -o) with the repository already filled, as ci/lead-gate.sh fills it,
#         and python3. Cost: about 4 minutes on 4 cores (one cold build, three warm builds, four tests).
#
# Claims, each on the scratch copy:
#   C1 A rerun with no change compiles nothing (no "Compiling N source files"), logs "Nothing to
#      compile" for use-core compile and testCompile and for use-gui compile and testCompile, and
#      leaves the mtime of every merged grammar and every generated parser source unchanged.
#   C2 One line appended to OCLBase.gpart regenerates all six parsers and recompiles use-core.
#   C3 One line appended to USE.gpart regenerates only the USE grammar and its parser, and
#      recompiles use-core.
#   C4 The four ArchUnit tests pass and every file they write is under a target/ folder. The
#      reports exist under use-core/target and use-gui/target.
#   C6 Each merged grammar equals its parts in POM order, with CR bytes removed and a newline added
#      after a part that does not end in one. This is the format the merge step wrote before.
#   C7 A grammar part restored with an older time and its earlier content takes the merged grammars
#      back to that content: none of the six keeps the edit, and all six parsers are regenerated.
#      This is what `cp -p`, `tar x` and a git checkout of an older file do to a part.
# Left to CI, which runs the whole suite on every PR: C0 (the build succeeds on top of a target/ of
# the old layout) and C5 (the test counts stay as they were: use-core 449 + 1 IT, use-gui 18 + 269 IT).
set -uo pipefail

src="${1:-}"
[ -n "$src" ] || { echo "REFUSE: usage: incremental.sh <checkout> [log dir]"; exit 2; }
[ -d "$src" ] || { echo "REFUSE: $src is not a folder"; exit 2; }
src="$(cd "$src" && pwd)"
for f in mvnw use-core/pom.xml use-gui/pom.xml; do
	[ -f "$src/$f" ] || { echo "REFUSE: $src has no $f"; exit 2; }
done
[ -d "$HOME/.m2/repository" ] || { echo "REFUSE: no Maven repository at $HOME/.m2/repository, so ./mvnw -o cannot run"; exit 2; }
command -v python3 >/dev/null || { echo "REFUSE: python3 is not on PATH"; exit 2; }
git -C "$src" rev-parse --git-dir >/dev/null 2>&1 || { echo "REFUSE: $src is not a git checkout (the copy is made from git ls-files)"; exit 2; }

logs="${2:-$(mktemp -d "${TMPDIR:-/tmp}/incremental-logs.XXXXXX")}"
mkdir -p "$logs"
wd="$(mktemp -d "${TMPDIR:-/tmp}/incremental-copy.XXXXXX")"
trap 'rm -rf "$wd"' EXIT
start=$SECONDS

# The copy holds the checkout's working tree, so an uncommitted fix is tested, and no target/.
git -C "$src" ls-files -z --cached --others --exclude-standard \
	| (cd "$src" && tar --null --ignore-failed-read -T - -cf -) 2>/dev/null | tar -x -C "$wd"
cd "$wd" || exit 2
[ -f use-core/pom.xml ] || { echo "REFUSE: the copy of $src is empty"; exit 2; }

B=(./mvnw -o -B -pl 'use-core,use-gui' -am)
G=use-core/target/generated-sources/antlr3
fails=0
ok() { if [ "$2" = 0 ]; then echo "PASS $1"; else echo "FAIL $1"; fails=$((fails + 1)); fi; }
refuse() { echo "REFUSE: $1"; exit 2; }
mt() { stat -c '%n %Y.%y' "$@" 2>/dev/null; }
snap() { mt "${grammars[@]}"; find "$G" -name '*.java' | sort | xargs -r stat -c '%n %Y.%y'; }
# Appends a comment line to a grammar part, two seconds after the last build, so that Ant's
# one-second time granularity cannot hide the change. The line changes the merged grammar, which a
# lone newline would not: a part without a final newline is merged with one added anyway.
touch_part() { sleep 2; printf '\n// incremental.sh\n' >> "$1"; }

# The merge table of the POM: "<merged grammar>\t<part>:<part>..." per grammar, in POM order. A part
# is a path relative to use-core/.
# It reads the Ant concat form and the merge-maven-plugin form of use-core/pom.xml.
table="$logs/merge-table.tsv"
python3 -I - use-core/pom.xml > "$table" <<'PY' || refuse "cannot read the grammar merges of use-core/pom.xml"
import re, sys
pom = open(sys.argv[1], encoding="utf-8").read()
base = "use-core/target"
out = []
for m in re.finditer(r'<concat\s+destfile="\$\{project\.build\.directory\}/([^"]+)"[^>]*>(.*?)</concat>', pom, re.S):
    parts = re.findall(r'<filelist[^>]*files="([^"]+)"', m.group(2))
    # The merge writes to antlr3-grammars-merged/ and copies the grammars that changed to
    # antlr3-grammars/, which is the folder antlr3 reads: judge that folder.
    out.append((base + "/" + m.group(1).replace("antlr3-grammars-merged/", "antlr3-grammars/", 1), parts))
for m in re.finditer(r'<target>\$\{project\.build\.directory\}/([^<]+\.g)</target>\s*<sources>(.*?)</sources>', pom, re.S):
    parts = [p.strip() for p in re.findall(r'<source>(.*?)</source>', m.group(2), re.S)]
    out.append((base + "/" + m.group(1), parts))
if len(out) != 6:
    sys.exit("expected 6 grammar merges, found %d" % len(out))
for target, parts in out:
    print(target + "\t" + ":".join(parts))
PY
mapfile -t grammars < <(cut -f1 "$table")

# Setup, not a claim: a cold build, so that every later build runs on top of a target/ of this POM.
"${B[@]}" verify -DskipTests > "$logs/cold.log" 2>&1 || refuse "the cold build fails (log: $logs/cold.log); C0 belongs to CI"
for g in "${grammars[@]}"; do [ -f "$g" ] || refuse "the cold build left no merged grammar at $g"; done
mapfile -t parsers < <(find "$G" -name '*Parser.java' | sort)
[ "${#parsers[@]}" = 6 ] || refuse "the cold build left ${#parsers[@]} parser sources under $G, expected 6"

# C6, on the grammars of the cold build.
python3 -I - "$table" <<'PY' > "$logs/c6.txt" 2> "$logs/c6.err"; st=$?
import sys
bad = []
for line in open(sys.argv[1], encoding="utf-8"):
    target, parts = line.rstrip("\n").split("\t")
    want = b""
    for p in parts.split(":"):
        data = open("use-core/" + p, "rb").read().replace(b"\r", b"")
        want += data if data.endswith(b"\n") else data + b"\n"
    try:
        have = open(target, "rb").read()
    except OSError:
        have = None
    if have != want:
        bad.append(target.rsplit("/", 1)[-1])
print(" ".join(bad))
sys.exit(1 if bad else 0)
PY
ok "C6 merged grammars equal their parts; differing: [$(cat "$logs/c6.txt")$(head -c 200 "$logs/c6.err")]" $st

# C1. A rerun with no change.
before="$(snap)"
"${B[@]}" verify -DskipTests > "$logs/c1.log" 2>&1; rc=$?
after="$(snap)"
n="$(grep -cE 'Compiling [0-9]+ source files' "$logs/c1.log")"
u="$(grep -c 'Nothing to compile - all classes are up to date' "$logs/c1.log")"
if [ "$rc" = 0 ] && [ "$n" = 0 ] && [ "$u" = 4 ] && [ "$before" = "$after" ]; then st=0; else st=1; fi
ok "C1 rerun with no change: exit=$rc compiles=$n nothing-to-compile=$u (want 0 and 4) grammars and generated sources unchanged=$([ "$before" = "$after" ] && echo yes || echo no)" $st

# C2. One byte in OCLBase.gpart.
F=use-core/src/main/resources/grammars/base/OCLBase.gpart
touch_part "$F"
"${B[@]}" verify -DskipTests > "$logs/c2.log" 2>&1; rc=$?
newer="$(find "$G" -name '*Parser.java' -newer "$F" | wc -l)"
grep -q 'Recompiling the module because of changed source code' "$logs/c2.log"; rec=$?
if [ "$rc" = 0 ] && [ "$newer" = 6 ] && [ "$rec" = 0 ]; then st=0; else st=1; fi
ok "C2 OCLBase.gpart changed: exit=$rc parsers regenerated=$newer/6 use-core recompiled=$([ "$rec" = 0 ] && echo yes || echo no)" $st

# C3. One byte in USE.gpart. The copy keeps the change of C2, which the build already took in.
F=use-core/src/main/resources/grammars/use/USE.gpart
touch_part "$F"
"${B[@]}" verify -DskipTests > "$logs/c3.log" 2>&1; rc=$?
g="$(find use-core/target/antlr3-grammars -name '*.g' -newer "$F" | sed 's#.*/##' | sort | tr '\n' ' ')"
p="$(find "$G" -name '*.java' -newer "$F" | sed 's#.*/##; s#\(Lexer\|Parser\)\.java$##' | sort -u | tr '\n' ' ')"
grep -q 'Recompiling the module because of changed source code' "$logs/c3.log"; rec=$?
if [ "$rc" = 0 ] && [ "$g" = "USE.g " ] && [ "$p" = "USE " ] && [ "$rec" = 0 ]; then st=0; else st=1; fi
ok "C3 USE.gpart changed: exit=$rc grammars=[$g] generated sources of=[$p] use-core recompiled=$([ "$rec" = 0 ] && echo yes || echo no)" $st

# C4. The four ArchUnit tests, then every file outside a target/ folder, before and after.
outside() { find . -name target -prune -o -type f -print | sort; }
outside > "$logs/files-before.txt"
"${B[@]}" test -Dsurefire.failIfNoSpecifiedTests=false \
	-Dtest='MavenCyclicDependenciesCoreTest,MavenLayeredArchitectureTest,AntCyclicDependenciesGUITest,MavenCyclicDependenciesGUITest' \
	> "$logs/c4.log" 2>&1; rc=$?
outside > "$logs/files-after.txt"
extra="$(comm -13 "$logs/files-before.txt" "$logs/files-after.txt" | tr '\n' ' ')"
ran=0
for t in MavenCyclicDependenciesCoreTest MavenLayeredArchitectureTest AntCyclicDependenciesGUITest MavenCyclicDependenciesGUITest; do
	grep -qE "Tests run: [1-9][0-9]*, Failures: 0, Errors: 0.* -+ in .*\.$t\$" "$logs/c4.log" && ran=$((ran + 1))
done
if [ -s use-core/target/archunit-results/cycles-current-failure-report.txt ] && [ -e use-gui/target/archunit-results/layers-current-failure-report.txt ]; then rep=0; else rep=1; fi
if [ "$rc" = 0 ] && [ "$ran" = 4 ] && [ -z "$extra" ] && [ "$rep" = 0 ]; then st=0; else st=1; fi
ok "C4 ArchUnit tests: exit=$rc passing classes=$ran/4 reports under target/=$([ "$rep" = 0 ] && echo yes || echo no) files outside target/: [${extra% }]" $st

# C7. A part restored with an older time. cp -p keeps the time of the saved copy, as tar x does.
F=use-core/src/main/resources/grammars/base/OCLBase.gpart
cp -p "$F" "$logs/OCLBase.gpart.saved"
sleep 2
printf '// incremental.sh C7\n' >> "$F"
"${B[@]}" verify -DskipTests > "$logs/c7-edit.log" 2>&1; rc1=$?
held="$(grep -l 'incremental.sh C7' "${grammars[@]}" | wc -l)"
sleep 2
ref="$logs/c7-ref"; : > "$ref"
sleep 2
cp -p "$logs/OCLBase.gpart.saved" "$F"
"${B[@]}" verify -DskipTests > "$logs/c7-restore.log" 2>&1; rc2=$?
stale="$(grep -l 'incremental.sh C7' "${grammars[@]}" | sed 's#.*/##' | tr '\n' ' ')"
regen="$(find "$G" -name '*Parser.java' -newer "$ref" | wc -l)"
if [ "$rc1" = 0 ] && [ "$rc2" = 0 ] && [ "$held" = 6 ] && [ -z "$stale" ] && [ "$regen" = 6 ]; then st=0; else st=1; fi
ok "C7 part restored with an older time: exit=$rc1/$rc2 grammars with the edit=$held/6 grammars still holding it after the restore=[${stale% }] parsers regenerated=$regen/6" $st

echo "incremental: took $((SECONDS - start)) s, logs in $logs"
if [ "$fails" = 0 ]; then echo "incremental: ALL PASS"; exit 0; fi
echo "incremental: SOME FAIL"; exit 1
