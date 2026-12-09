#!/usr/bin/env bash
# CI entry of verify-tla-plugin-model: builds the ModelValidator jar, runs every row of cases.tsv, then plants the
# routes of planted-routes.md in copies of the plugin and runs the gate on each.
# Usage: ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>
# The plugin jar is not used. It keeps the argument list of every ci.sh the same.
set -uo pipefail
[ "$#" -eq 4 ] || { sed -n '4p' "$0" >&2; exit 2; }
here=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "$here/../../.." && pwd)
"$repo/ci/build-and-test.sh" --build-only "$1" "$4/mv" >"$4/mv-build.txt" 2>&1 \
	|| { echo "FAIL ModelValidator build"; tail -20 "$4/mv-build.txt"; exit 1; }
bad=0
python3 -I "$here/check.py" "$1" "$4/mv/ModelValidatorPlugin.jar" "$4/evidence" || bad=1
"$here/planted-routes.sh" "$1" "$3" "$4/planted" || bad=1
exit "$bad"
