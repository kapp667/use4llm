#!/usr/bin/env bash
# CI entry of verify-tla-plugin-model: builds the ModelValidator jar, then runs every row of cases.tsv.
# Usage: ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>
# The plugin jar and tla2tools.jar are not used. They keep the argument list of every ci.sh the same.
set -uo pipefail
[ "$#" -eq 4 ] || { sed -n '3p' "$0" >&2; exit 2; }
here=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "$here/../../.." && pwd)
"$repo/ci/build-and-test.sh" --build-only "$1" "$4/mv" >"$4/mv-build.txt" 2>&1 \
	|| { echo "FAIL ModelValidator build"; tail -20 "$4/mv-build.txt"; exit 1; }
python3 -I "$here/check.py" "$1" "$4/mv/ModelValidatorPlugin.jar" "$4/evidence"
