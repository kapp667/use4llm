#!/usr/bin/env bash
# CI entry of verify-tla-plugin-model: runs every row of cases.tsv with the ModelValidator jar that the
# reactor built, plugins/ModelValidator/target/ModelValidatorPlugin.jar, then plants the
# routes of planted-routes.md in copies of the plugin and runs the gate on each.
# Usage: ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>
# The plugin jar is not used. It keeps the argument list of every ci.sh the same.
# Exits 2 with "missing input: <path>" when the ModelValidator jar is absent.
set -uo pipefail
[ "$#" -eq 4 ] || { sed -n '5p' "$0" >&2; exit 2; }
here=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "$here/../../.." && pwd)
mvjar="$repo/plugins/ModelValidator/target/ModelValidatorPlugin.jar"
[ -f "$mvjar" ] || { echo "missing input: $mvjar" >&2; exit 2; }
bad=0
python3 -I "$here/check.py" "$1" "$mvjar" "$4/evidence" || bad=1
"$here/planted-routes.sh" "$1" "$3" "$4/planted" || bad=1
exit "$bad"
