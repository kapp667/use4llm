#!/usr/bin/env bash
# The live check of PS: settings and command words that the plugin used to lose, each in its own `-q` run of the real
# USE shell with the plugin jar. One line per claim: PASS <id>, or FAIL <id> <what differs>.
# Each call works in a fresh folder under <work dir> and deletes nothing.
# Public journey: .claude/skills/verify-tla-plugin/journeys/setting-not-read
# Usage: live-check.sh <USE home> <TlaPlugin.jar> <tla2tools.jar> <work dir>
set -euo pipefail
USE_HOME=$(cd "$1" && pwd); PLUGIN=$(realpath "$2"); TLC=$(realpath "$3"); mkdir -p "$4"
WORK=$(mktemp -d "$(realpath "$4")/ps.XXXXXX")
HERE=$(cd "$(dirname "$0")" && pwd)
mkdir -p "$WORK$HOME/plugins" "$WORK/run"
for p in "$USE_HOME"/*; do [ "$(basename "$p")" = lib ] || ln -s "$p" "$WORK$HOME "$p")"; done
for p in "$USE_HOME"/lib/*; do [ "$(basename "$p")" = plugins ] || ln -s "$p" "$WORK$HOME/$(basename "$p")"; done
cp "$PLUGIN" "$WORK$HOME/plugins/TlaPlugin.jar"
exec python3 "$HERE/live_check.py" "$WORK/home" "$TLC" "$WORK/run"
