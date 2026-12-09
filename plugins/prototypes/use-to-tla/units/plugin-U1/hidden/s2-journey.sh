#!/usr/bin/env bash
# Hidden journey of claim S2: mapempty.use is given to `open`, then `tla out` runs in the real USE shell.
# Public journey: .claude/skills/verify-tla-plugin/journeys/no-model-parse-error
# Usage: s2-journey.sh <USE home> <use-gui.jar of the fork> <plugin jar or "none"> <mapempty.use>
# Prints the transcript without the JVM "Picked up" lines, then "exit=<code>" and "out-files=<n>".
set -u
use_home=$1; gui=$2; plugin=$3; model=$4
run=$(mktemp -d)
home=$run/home
mkdir -p "$home/lib/plugins"
for p in "$use_home"/*; do [ "$(basename "$p")" = lib ] || ln -s "$p" "$home/"; done
for p in "$use_home"/lib/*; do [ "$(basename "$p")" = plugins ] || ln -s "$p" "$home/lib/"; done
[ "$plugin" = none ] || cp "$plugin" "$home/lib/plugins/TlaPlugin.jar"
cd "$run" || exit 2
printf 'open %s\ntla out\nquit\n' "$model" | java -jar "$gui" -H="$home" -nogui -nr 2>&1 | grep -v '^Picked up' | sed -e "s#$model#mapempty.use#g" -e 's#in [0-9.,]*m\?s#in <t>#'
echo "exit=${PIPESTATUS[1]}"
echo "out-files=$(find out -name '*.tla' -o -name '*.cfg' 2>/dev/null | wc -l)"
