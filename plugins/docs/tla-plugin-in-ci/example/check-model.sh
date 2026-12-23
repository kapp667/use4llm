#!/usr/bin/env bash
# Checks one USE model with TLC. The exit status is 0 only when TLC found no error and checked
# every element of the model, or every element that the expect file does not name.
# Usage: ./check-model.sh <model.use> [<expect file>]   (from the folder that holds tools/)
#   TIME_LIMIT  the most seconds that TLC may run, 300 by default
#   CONSTANTS   the values of the model's constants, such as 'capacity = 3, rooms = 2'
# Writes out/<model name>/: the commands for USE, the TLA+ files and tla-verdict.json.
set -euo pipefail

use=tools/use-7.5.0/bin/use
jar="$PWD/tools/tla2tools.jar"   # TLC runs in another folder, so its path is absolute

if [ $# -lt 1 ] || [ $# -gt 2 ]; then
	echo "usage: ./check-model.sh <model.use> [<expect file>]" >&2
	exit 1
fi
for file in "$use" "$jar" "$@"; do
	if [ ! -f "$file" ]; then
		echo "NOT CHECKED: there is no file $file (./get-tools.sh fills tools/)" >&2
		exit 1
	fi
done

model="$1"
out="out/$(basename "$model" .use)"
verdict="$out/tla-verdict.json"
rm -rf "$out"
mkdir -p "$out"

{
	if [ -n "${CONSTANTS:-}" ]; then echo "constants $CONSTANTS"; fi
	echo "tla -check -tlc \"$jar\" -timeout ${TIME_LIMIT:-300} ${2:+-expect \"$2\"} \"$out\""
} > "$out/commands.txt"

# Without -q, USE exits 0 whatever the outcome.
status=0
"$use" -nogui -nr -q "$model" "$out/commands.txt" </dev/null || status=$?

if [ ! -f "$verdict" ]; then
	echo "NOT CHECKED: $model: USE exited $status and wrote no verdict for $out/commands.txt"
	exit $((status == 0 ? 1 : status))
fi
jq . "$verdict" || true
outcome=$(jq -r .outcome "$verdict") || outcome="unreadable verdict"
left_out=$(jq -r '[(.slice // [])[] | select(.status != "translated") | .element] + (.never_enabled // []) | join(", ")' "$verdict") || left_out=unknown
note="${left_out:+, not checked: $left_out}"
if [ "$status" -eq 0 ] && jq -e '.schema == 1 and .exit_status == 0 and .outcome == "pass"' "$verdict" >/dev/null; then
	echo "PASS: $model: $(jq -r .distinct_states "$verdict") distinct states$note"
	exit 0
fi
echo "FAIL: $model: $outcome, USE exited $status$note"
exit $((status == 0 ? 1 : status))
