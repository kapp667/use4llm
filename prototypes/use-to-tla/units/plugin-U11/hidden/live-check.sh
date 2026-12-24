#!/bin/bash
# Live check of U11: core.use, then tla -check. Pass: no error line and exit 0 (TLC NoError), USE's check
# reports 0 failures at n = 0, 1 and 2, and a copy with overlapFirst negated gives INVARIANT_VIOLATED overlapFirst
# in TLC while USE's check fails overlapFirst. Usage: live-check.sh <checkout> <tlc_jar>
# Public journey: .claude/skills/verify-tla-plugin/journeys/expr-core-checked
C=$(cd "$1" && pwd); TLC=$2
UH=$C/bazel-bin/use-assembly/use_home; M=$C/p2p/tla-plugin/handover/models/a/core.use
W=$(mktemp -d); cd "$W" || exit 2
use() { java -jar "$UH/lib/use-gui.jar" -H="$UH" -nogui -nr "$@" < /dev/null 2>&1 | grep -v "Picked up"; }
fail=0
printf 'tla -check -tlc %s out\n' "$TLC" > t.cmd
out=$(use "$M" t.cmd); echo "$out" | grep "tla:" ; rm -rf out; java -jar "$UH/lib/use-gui.jar" -H="$UH" -nogui -nr -q "$M" t.cmd < /dev/null > /dev/null 2>&1; code=$?
echo "core: exit $code"; { [ $code -eq 0 ] && ! echo "$out" | grep -q "Error"; } || fail=1
printf '!create c : C\ncheck\n!c.inc()\ncheck\n!c.inc()\ncheck\n' > u.cmd
n=$(use "$M" u.cmd | grep -c "checked 27 invariants.*0 failures"); echo "USE check: $n of 3 states with 0 failures"; [ "$n" -eq 3 ] || fail=1
sed 's/^  inv overlapFirst: \(.*\)$/  inv overlapFirst: not (\1)/' "$M" > neg.use
rm -rf out; out=$(use neg.use t.cmd); echo "$out" | grep "tla:"; echo "$out" | grep -q "INVARIANT_VIOLATED overlapFirst" || fail=1
use neg.use u.cmd | grep -q "overlapFirst.*FAILED" || fail=1
rm -rf "$W"; [ $fail -eq 0 ] && echo "LIVE PASS" || echo "LIVE FAIL"; exit $fail
