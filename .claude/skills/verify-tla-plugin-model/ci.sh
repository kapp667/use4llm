#!/usr/bin/env bash
# CI entry of verify-tla-plugin-model: runs every row of cases.tsv with the ModelValidator plugin jar.
# Usage: ci.sh <USE home> <plugin jar> <tla2tools.jar> <work dir>
# The ModelValidator jar is $MV_JAR when that variable is set. Otherwise it is <USE home>/lib/plugins/
# ModelValidatorPlugin.jar when the USE home holds it, and otherwise the Maven build's
# bazel-bin/use-assembly/use_home/lib/plugins/ModelValidatorPlugin.jar.
# The plugin jar is not used. It keeps the argument list of every ci.sh the same.
# Exits 2 with "missing input: <path>" when the ModelValidator jar is absent.
set -uo pipefail
[ "$#" -eq 4 ] || { sed -n '5p' "$0" >&2; exit 2; }
here=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "$here/../../.." && pwd)
if [ -n "${MV_JAR:-}" ]; then
  mvjar=$MV_JAR
elif [ -f "$1/lib/plugins/ModelValidatorPlugin.jar" ]; then
  mvjar="$1/lib/plugins/ModelValidatorPlugin.jar"
else
  mvjar="$repo/bazel-bin/use-assembly/use_home/lib/plugins/ModelValidatorPlugin.jar"
fi
[ -f "$mvjar" ] || { echo "missing input: $mvjar" >&2; exit 2; }
bad=0
python3 -I "$here/check.py" "$1" "$mvjar" "$4/evidence" || bad=1
exit "$bad"
