#!/usr/bin/env bash
# Run one journey through the real USE shell and judge the transcript against the journey's expectation.
# Usage: drive.sh <journey dir> <evidence dir>
#   journey dir:   holds model.use, commands.cmd (USE shell commands, one per line, ending with exit),
#                  expected.txt (the whole normalized transcript) and, optionally, exit-status (default 0),
#                  flags (extra USE options, such as -q, on one line) and other .use and .cmd files that the
#                  journey imports or opens
#   evidence dir:  must be new or empty. Gets run/ (the copy USE ran in), transcript.raw.txt (stdout and
#                  stderr of USE), transcript.txt (normalized), status, expected.txt, diff.txt and verdict.
# Normalizing drops the JVM's "Picked up ..." lines, replaces timings such as "in 0.010s" with "in <t>" and drops
# the path of run/ before a file name.
# Prints PASS or FAIL as its last line and exits 0 only on PASS. Exit 2 means it could not run USE at all.
# USE_HOME: a USE 7.5.0 release (the folder with etc/); unset, ci/journeys/use-home.sh fetches one.
# DRIVE_TIMEOUT: seconds allowed for the run (default 120).
set -euo pipefail

[ "$#" -eq 2 ] || { sed -n '2,14p' "$0" >&2; exit 2; }
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
root="$(cd "$here/../../../.." && pwd)"
journey="$(cd "$1" && pwd)"
mkdir -p "$2"
ev="$(cd "$2" && pwd -P)"
jar="${USE_JAR:-$root/bazel-bin/use-assembly/use_home/lib/use-gui.jar}"
. "$root/ci/journeys/use-home.sh"

[ -f "$USE_HOME/etc/use.properties" ] || { echo "missing input: $USE_HOME/etc/use.properties" >&2; exit 2; }
[ -f "$jar" ] || { echo "no $jar; build first (see SKILL.md, Launch)" >&2; exit 2; }
for f in model.use commands.cmd expected.txt; do
	[ -f "$journey/$f" ] || { echo "journey $journey has no $f" >&2; exit 2; }
done
[ -z "$(ls -A "$ev")" ] || { echo "$ev is not empty; evidence is never overwritten" >&2; exit 2; }

mkdir "$ev/run"
cp "$journey"/*.use "$journey"/*.cmd "$ev/run/"
cp "$journey/expected.txt" "$ev/expected.txt"
want_status="$(cat "$journey/exit-status" 2>/dev/null || echo 0)"
flags="$(cat "$journey/flags" 2>/dev/null || true)"

status=0
# shellcheck disable=SC2086 # $flags holds options split on spaces
(cd "$ev/run" && timeout --kill-after=10 "${DRIVE_TIMEOUT:-120}" java -Djava.awt.headless=true -Djava.util.prefs.userRoot="$ev/run" -Djava.io.tmpdir="$ev/run" -jar "$jar" \
	-H="$USE_HOME" -nogui -nr $flags model.use commands.cmd </dev/null >"$ev/transcript.raw.txt" 2>&1) || status=$?
echo "$status" >"$ev/status"
run_path="$(printf '%s' "$ev/run/" | sed 's/[][\.*^$|]/\\&/g')"
grep -v '^Picked up ' "$ev/transcript.raw.txt" | sed -E 's/ in [0-9.,]+m?s([,.])/ in <t>\1/' | sed "s|$run_path||g" >"$ev/transcript.txt" || true

verdict=PASS
if ! diff -u "$ev/expected.txt" "$ev/transcript.txt" >"$ev/diff.txt"; then verdict=FAIL; fi
if [ "$status" != "$want_status" ]; then
	echo "exit status $status, expected $want_status" >>"$ev/diff.txt"; verdict=FAIL
fi
echo "$verdict" >"$ev/verdict"
echo "evidence: $ev (exit status $status)"
[ "$verdict" = PASS ] || cat "$ev/diff.txt"
echo "$verdict"
[ "$verdict" = PASS ]
