#!/bin/bash
# Hidden live check of U16. Builds nothing.
# usage: live.sh USE_HOME TLC_JAR SCRATCH
# Prints "PASS live", or one "FAIL <case>: <why>" line per failing case.
set -u
H=$1; T=$2; S=$3
HERE=$(cd "$(dirname "$0")" && pwd)
SELF="$HERE/models/tla-plugin.use"   # the self-model at the U16 head
fails=0
fail() { echo "FAIL $1: $2"; fails=$((fails + 1)); }

# run CASE MODEL TLA_ARGS... -> sets $D (case folder), $RC (exit of use -q)
run() {
	local c=$1 m=$2; shift 2
	D="$S/$c"; rm -rf "$D"; mkdir -p "$D"; cp "$m" "$D/"
	printf '%s\nexit\n' "tla $*" > "$D/script.cmd"
	(cd "$D" && java -Djava.util.prefs.userRoot="$D" -Djava.io.tmpdir="$D" -jar "$H/lib/use-gui.jar" -H="$H" -nogui -nr -q \
		"$(basename "$m")" script.cmd > "$D/transcript.txt" 2>&1 < /dev/null)
	RC=$?
}

# verdict CASE PY_EXPR -> true when the expression holds on the verdict file v
verdict() {
	python3 -I -c 'import json,sys
v = json.load(open(sys.argv[1]))
s = {e["element"]: e for e in v.get("slice", [])}
removed = {k for k, e in s.items() if e["status"] == "removed"}
codes = [r["code"] for r in v.get("refusals", [])]
sys.exit(0 if eval(sys.argv[2]) else 1)' "$D/out/tla-verdict.json" "$1" 2>/dev/null
}

no_spec() { ! ls "$D"/out/*.tla "$D"/out/*.cfg > /dev/null 2>&1; }

REMOVED='{"Counter::r", "Counter::boost", "Counter::drift", "Counter::Pos"}'

# 1. A partial pass on u16-slice.use: exit 3, the four removed elements in the verdict file.
run slice "$HERE/models/u16-slice.use" -check -tlc "$T" out
[ "$RC" = 3 ] || fail slice "exit $RC, expected 3"
verdict "v['outcome'] == 'partial_pass' and $REMOVED <= removed and s['Counter::n']['status'] == 'translated'" \
	|| fail slice "verdict file lacks partial_pass or the removed elements"

# 2. The same run with -expect naming every removed element: exit 0, pass.
printf 'Counter::r\nCounter::boost\nCounter::drift\nCounter::Pos\n' > "$S/expect.txt"
run expect "$HERE/models/u16-slice.use" -check -tlc "$T" -expect "$S/expect.txt" out
[ "$RC" = 0 ] || fail expect "exit $RC, expected 0"
verdict "v['outcome'] == 'pass' and v.get('unexpected') == []" || fail expect "verdict file is not a pass with no unexpected element"

# 3. The self-model: exit 4, ONLY_INITIAL_STATES, a slice of 8 classes.
run self "$SELF" -check -tlc "$T" out
[ "$RC" = 4 ] || fail self "exit $RC, expected 4"
verdict "codes == ['ONLY_INITIAL_STATES'] and sum(1 for e in s.values() if e['kind'] == 'class' and e['status'] == 'translated') == 8" \
	|| fail self "verdict file lacks ONLY_INITIAL_STATES or a slice of 8 classes"

# 4. A deadlock on a slice that removed steps: exit 4, DEADLOCK_ON_SLICE.
run deadlock "$HERE/models/u16-slice-deadlock.use" -check -tlc "$T" out
[ "$RC" = 4 ] || fail deadlock "exit $RC, expected 4"
verdict "codes == ['DEADLOCK_ON_SLICE']" || fail deadlock "verdict file lacks DEADLOCK_ON_SLICE"

# 5. Without -check, a slice that is not whole: exit 3, generated_partial, the spec written.
run partial "$HERE/models/u16-slice.use" out
[ "$RC" = 3 ] || fail partial "exit $RC, expected 3"
verdict "v['outcome'] == 'generated_partial' and $REMOVED <= removed" || fail partial "verdict file lacks generated_partial or the slice"
ls "$D"/out/Slice.tla > /dev/null 2>&1 || fail partial "no Slice.tla written"

# 6. A model with no class: exit 4, EMPTY_SLICE, no .tla or .cfg file.
run empty "$HERE/models/u16-empty.use" -check -tlc "$T" out
[ "$RC" = 4 ] || fail empty "exit $RC, expected 4"
verdict "codes == ['EMPTY_SLICE']" || fail empty "verdict file lacks EMPTY_SLICE"
no_spec || fail empty "a .tla or .cfg file was left"

[ "$fails" = 0 ] && echo "PASS live"
exit "$fails"
