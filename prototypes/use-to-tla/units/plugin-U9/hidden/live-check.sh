#!/usr/bin/env bash
# Hidden live check of U9: u9c-wrong.use (refines atomic, no map) with `tla -check out`.
# Public journey: .claude/skills/verify-tla-plugin/journeys/refines-violated
# Pass: the plugin prints `PROPERTY_VIOLATED Refines after 1 steps` (a trace of 2 states, the first
# acquire), and the shell exits 2 under -q. The judge is LockedWrong.tla, which TLC refutes on the
# same 2-state trace. Usage: live-check.sh <checkout> <tla2tools.jar>
# BAZEL_OUTPUT_BASE, when set, is passed to bazel as --output_base. No symlink is made in the checkout.
set -u
checkout=$(cd "$1" && pwd)
tlc=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cd "$checkout" || exit 2
ob=${BAZEL_OUTPUT_BASE:+--output_base=$BAZEL_OUTPUT_BASE}
# shellcheck disable=SC2086
bazel $ob build --symlink_prefix=/ //use-assembly:use_home > "$work/build.log" 2>&1 || { tail -20 "$work/build.log"; echo "FAIL build"; exit 1; }
# shellcheck disable=SC2086
home=$(bazel $ob info bazel-bin 2>/dev/null)/use-assembly/use_home
cp "$checkout/p2p/tla-plugin/handover/models/b/u9c-wrong.use" "$work/model.use"
printf 'tla -check -tlc %s out\nexit\n' "$tlc" > "$work/script.cmd"
cd "$work" || exit 2
timeout 300 java -jar "$home/lib/use-gui.jar" -H="$home" -nogui -nr model.use script.cmd > transcript.txt 2>&1
rm -rf out
timeout 300 java -jar "$home/lib/use-gui.jar" -H="$home" -nogui -nr -q model.use script.cmd > /dev/null 2>&1
code=$?
grep '^Error: tla:' transcript.txt
expected='Error: tla: PROPERTY_VIOLATED Refines after 1 steps'
if grep -qxF "$expected" transcript.txt && [ "$code" -eq 2 ]; then
  echo "PASS PropertyViolated Refines with a 2-state trace, exit 2"
  exit 0
fi
echo "FAIL expected '$expected' and exit 2 under -q, got exit $code"
exit 1
