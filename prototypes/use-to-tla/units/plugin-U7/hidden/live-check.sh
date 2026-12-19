#!/bin/bash
# Hidden live check of U7: pick.use, then `tla -check out` in the real USE shell with the plugin jar.
# Pass: no Error line, and TLC on the generated spec reports no error with 8 distinct states of (s, ok, n).
# Usage: live-check.sh <checkout> <tla2tools.jar>. BAZEL_FLAGS (startup flags, such as --output_base) is optional.
# Public journey: .claude/skills/verify-tla-plugin/journeys/choice-lowered
set -u
CO=$(readlink -f "$1"); TLC=$(readlink -f "$2")
WORK=$(mktemp -d); trap 'rm -rf "$WORK"' EXIT
cd "$CO" || exit 2
bazel ${BAZEL_FLAGS:-} build --symlink_prefix=/ //use-assembly:use_home > "$WORK/build.log" 2>&1 || { tail -5 "$WORK/build.log"; echo "FAIL build"; exit 1; }
HOME_DIR=$(bazel ${BAZEL_FLAGS:-} info bazel-bin 2>/dev/null)/use-assembly/use_home
cd "$WORK"
printf 'tla -check -tlc %s out\nexit\n' "$TLC" > script.cmd
java -jar "$HOME_DIR/lib/use-gui.jar" -H="$HOME_DIR" -nogui -nr "$CO/p2p/tla-plugin/handover/models/a/pick.use" script.cmd 2>&1 \
  | grep -v '^Picked up' > transcript.txt
if grep -q 'Error' transcript.txt || [ ! -f out/Pick.tla ]; then
  grep 'Error' transcript.txt | head -5; echo "FAIL the tla command did not check pick.use"; exit 1
fi
cd out
timeout 300 java -cp "$TLC" tlc2.TLC -workers 1 -dump "$WORK/states" -config Pick.cfg Pick.tla > "$WORK/tlc.log" 2>&1
grep -q 'Model checking completed. No error has been found.' "$WORK/tlc.log" || { grep -E 'Error|violated' "$WORK/tlc.log" | head -3; echo "FAIL TLC reports an error"; exit 1; }
N=$(python3 -I - "$WORK/states.dump" <<'EOF'
import re, sys
keys = set()
for b in re.split(r"State \d+:\n", open(sys.argv[1]).read())[1:]:
    keys.add(tuple(re.search(r"/\\ Pool_%s = \(Pool_1 :> (.*?)\)\n" % v, b + "\n").group(1) for v in ("s", "ok", "n")))
print(len(keys))
EOF
)
if [ "$N" = 8 ]; then echo "PASS NoError with 8 states of (s, ok, n)"; exit 0; fi
echo "FAIL $N states of (s, ok, n), expected 8"; exit 1
