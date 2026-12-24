#!/usr/bin/env bash
# Hidden live check of U8: the plugin generates the spec of u9b-proc.use (two processes that call three
# procedures, one of them with a parameter and a local), and TLC checks it: NoError with 39 distinct states,
# the count of the PlusCal judge Proc.tla. Usage: live-check.sh <checkout> <tla2tools.jar>
# BAZEL_OUTPUT_BASE, when set, is passed to bazel as --output_base.
# Public journey: .claude/skills/verify-tla-plugin/journeys/procedure-lowered
set -u
checkout=$(cd "$1" && pwd)
tlc=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cd "$checkout" || exit 2
bazel ${BAZEL_OUTPUT_BASE:+--output_base=$BAZEL_OUTPUT_BASE} build //use-assembly:use_home > "$work/build.log" 2>&1 || { tail -20 "$work/build.log"; echo "FAIL build"; exit 1; }
home=$(bazel ${BAZEL_OUTPUT_BASE:+--output_base=$BAZEL_OUTPUT_BASE} info bazel-bin 2>/dev/null)/use-assembly/use_home
cp "$checkout/p2p/tla-plugin/handover/models/b/u9b-proc.use" "$work/model.use"
printf 'tla -check -tlc %s out\n' "$tlc" > "$work/script.cmd"
cd "$work" || exit 2
java -jar "$home/lib/use-gui.jar" -H="$home" -nogui -nr -q model.use script.cmd < /dev/null > out.txt 2>&1
code=$?
cat out.txt
echo "exit code: $code"
# A check that passes prints nothing and exits 0. The state count comes from TLC on the files the plugin wrote.
[ -f out/Proc.tla ] && (cd out && java -cp "$tlc" tlc2.TLC -workers 1 -config Proc.cfg Proc.tla > ../tlc.txt 2>&1)
grep -E 'distinct states|No error|Error' tlc.txt
if [ "$code" -eq 0 ] && grep -q 'No error has been found' tlc.txt && grep -Eq ' 39 distinct states found' tlc.txt; then
	echo "PASS live u9b-proc: NoError with 39 states"
	exit 0
fi
echo "FAIL live u9b-proc: expected NoError with 39 distinct states and exit 0"
exit 1
