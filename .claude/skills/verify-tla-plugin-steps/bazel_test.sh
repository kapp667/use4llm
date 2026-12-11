#!/usr/bin/env bash
# Bazel test entry of verify-tla-plugin-steps (prototype P13). Builds a USE home from declared runfiles in
# TEST_TMPDIR and runs steps_check.py on the first $STEPS_LIMIT bodies, with no digest store.
# Usage: bazel_test.sh <use-gui deploy jar> <plugin jar> <tla2tools.jar> <home file>...
set -euo pipefail
gui=$1 plugin=$2 tlc=$3
shift 3
home=$TEST_TMPDIR/use-home
mkdir -p "$home/lib/plugins"
cp "$gui" "$home/lib/use-gui.jar"
for f in "$@"; do
	rel=${f#*src/main/resources/}
	mkdir -p "$home/$(dirname "$rel")"
	cp "$f" "$home/$rel"
done
exec python3 -I .claude/skills/verify-tla-plugin-steps/steps_check.py "$home" "$plugin" "$tlc" \
	--jobs 4 --limit "${STEPS_LIMIT:-20}"
