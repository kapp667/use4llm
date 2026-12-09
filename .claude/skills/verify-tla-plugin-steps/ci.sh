#!/usr/bin/env bash
# CI entry of verify-tla-plugin-steps. Runs the first bodies of the scope on every run, and the whole scope
# when a file of the coverage record differs from the merge base with $TLA_BASE (default origin/TLA+), or
# when that base is not in the history.
# Usage: ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>
set -uo pipefail
[ "$#" -eq 4 ] || { sed -n '5p' "$0" >&2; exit 2; }
here=$(cd "$(dirname "$0")" && pwd)
cd "$here/../../.." || exit 2
# shellcheck disable=SC2016 # the backticks are literal Markdown
covered=$(awk '/^## Coverage record/{on=1; next} /^## /{on=0} on' "$here/SKILL.md" | sed -n 's/^| `\([^`]*\)` |.*/\1/p')
[ -n "$covered" ] || { echo "FAIL $here/SKILL.md: no covered file in the coverage record"; exit 1; }
mapfile -t paths <<<"$covered"
base=$(git merge-base "${TLA_BASE:-origin/TLA+}" HEAD 2>/dev/null) || base=
if [ -n "$base" ] && git diff --quiet "$base" HEAD -- "${paths[@]}"; then
	scope=(--limit "${STEPS_LIMIT:-40}"); echo "steps: covered files unchanged since $base, first ${STEPS_LIMIT:-40} bodies"
else
	scope=(); echo "steps: covered files changed or no base, whole scope"
fi
python3 -I "$here/steps_check.py" "$1" "$2" "$3" --jobs "$(nproc)" "${scope[@]}"
