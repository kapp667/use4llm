#!/usr/bin/env bash
# Checks one USE model with TLC. The exit status is 0 only when TLC checked an invariant, a property
# or deadlock, found no error, and covered every element of the model that the expect file does not name.
# Usage: ./check-model.sh <model>.use [<name>.expect]   (from the folder that holds tools/)
#   TIME_LIMIT  the most seconds that TLC may run, 300 by default
#   CONSTANTS   the values of the model's constants, such as 'capacity = 3, rooms = 2'
# Writes out/<model name>/: the commands for USE, the TLA+ files and tla-verdict.json.
set -euo pipefail

use=tools/use-7.5.0/bin/use
jar="$PWD/tools/tla2tools.jar"   # absolute, because older versions of the plugin accept no relative path

if [ $# -lt 1 ] || [ $# -gt 2 ] || [[ $1 != *.use ]] || [[ ${2-.expect} != *.expect ]]; then
	echo "usage: ./check-model.sh <model>.use [<name>.expect]" >&2
	exit 1
fi
for file in "$use" "$jar" "$@"; do
	if [ ! -f "$file" ]; then
		echo "NOT CHECKED: there is no file $file (./get-tools.sh fills tools/)" >&2
		exit 1
	fi
done

model="$1"
expect="${2:-}"
out="out/$(basename "$model" .use)"
verdict="$out/tla-verdict.json"
rm -rf "$out"
mkdir -p "$out"

# commands <output folder>: the commands for USE.
commands() {
	if [ -n "${CONSTANTS:-}" ]; then echo "constants $CONSTANTS"; fi
	echo "tla -check -tlc \"$jar\" -timeout ${TIME_LIMIT:-300} ${expect:+-expect \"$expect\"} \"$1\""
}
commands "$out" > "$out/commands.txt"

# Without -q, USE exits 0 whatever the outcome.
status=0
"$use" -nogui -nr -q "$model" "$out/commands.txt" </dev/null || status=$?

if [ -f "$verdict" ]; then jq . "$verdict" || true; fi

# With -q, USE hides its own errors, and older versions of the plugin hide theirs too. When the verdict does
# not explain the status, a second run without -q prints them all. It writes to a temporary folder, so out/
# keeps the files of the first run.
if ! jq -e --argjson status "$status" '.exit_status == $status' "$verdict" >/dev/null 2>&1; then
	again=$(mktemp -d)
	commands "$again" > "$again/commands.txt"
	echo "USE exited $status. Its output without -q:"
	"$use" -nogui -nr "$model" "$again/commands.txt" </dev/null 2>&1 || true
	echo   # USE ends with a prompt and no newline
	rm -rf "$again"
fi
if [ ! -f "$verdict" ]; then
	echo "NOT CHECKED: $model: USE exited $status and wrote no verdict for $out/commands.txt"
	exit $((status == 0 ? 1 : status))
fi

left_out=$(jq -r '[(.slice // [])[] | select(.status != "translated") | .element] + (.never_enabled // []) | join(", ")' "$verdict") || left_out=unknown
note="${left_out:+; not checked: $left_out}"
stale=$(jq -r '.expected_translated // [] | join(", ")' "$verdict") || stale=unknown
cfg="$out/$(jq -r .model "$verdict").cfg" || cfg=unknown
checked=$(sed -n 's/^INVARIANT //p; s/^PROPERTY //p; s/^CHECK_DEADLOCK TRUE$/deadlock/p' "$cfg" 2>/dev/null | paste -sd, | sed 's/,/, /g') || checked=

if [ "$status" -ne 0 ] || ! jq -e '.schema == 1 and .exit_status == 0 and .outcome == "pass"' "$verdict" >/dev/null; then
	problem="$(jq -r .outcome "$verdict" || echo "unreadable verdict"), USE exited $status"
elif [ -n "$stale" ]; then
	problem="the expect file names elements that were not left out: $stale"
elif [ -z "$checked" ]; then
	problem="TLC checked no invariant, no property and no deadlock"
else
	echo "PASS: $model: $(jq -r .distinct_states "$verdict") distinct states; checked: $checked$note"
	exit 0
fi
echo "FAIL: $model: $problem$note"
exit $((status == 0 ? 1 : status))
