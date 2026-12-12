#!/usr/bin/env bash
# Make a private USE copy that loads the ModelValidator jar the reactor built.
# Usage: setup.sh <USE install dir> <ModelValidator jar> <work dir>
#   USE install dir: the unpacked distribution of this checkout (see SKILL.md, Launch); lib/use-gui.jar is searched under it
#   ModelValidator jar: bazel-bin/use-assembly/use_home/lib/plugins/ModelValidatorPlugin.jar, built by
#                    bazel build //plugins/ModelValidator:ModelValidator_plugin; exits 2 with
#                    "missing input: <path>" when it is absent
#   work dir:        created if missing; gets jars/ and use/. Reuse it across drives;
#                    rerunning copies the jar again and refreshes use/.
# The private copy mirrors ci/oracle/run.sh: USE refuses a second plugin of the same name, so the
# bundled ModelValidator jar is removed before the jar under test is copied in.
set -euo pipefail

[ "$#" -eq 3 ] || { sed -n '2,11p' "$0" >&2; exit 2; }
[ -f "$2" ] || { echo "missing input: $2" >&2; exit 2; }
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
usedir="$(cd "$1" && pwd)"
mkdir -p "$3"
work="$(cd "$3" && pwd)"

usegui="$(find "$usedir" -path '*/lib/use-gui.jar' -not -path '*/lib/plugins/*' | sort | sed -n 1p)"
[ -n "$usegui" ] || { echo "use-gui.jar not found under $usedir" >&2; exit 1; }
usehome="$(dirname "$(dirname "$usegui")")"

# doctor.sh compares the private copy with jars/ and the sources with its time, so keep the time.
mkdir -p "$work/jars"
cp -p "$2" "$work/jars/ModelValidatorPlugin.jar"

rm -rf "$work/use"
mkdir -p "$work/use"
cp -r "$usehome/lib" "$work/use/"
for d in etc oclextensions; do
  if [ -d "$usehome/$d" ]; then cp -r "$usehome/$d" "$work/use/"; fi
done
rm -f "$work/use/lib/plugins"/ModelValidatorPlugin-*.jar
cp "$work/jars/ModelValidatorPlugin.jar" "$work/use/lib/plugins/"
echo "ready: $work/use/lib/use-gui.jar runs with $2"
echo "next: $here/doctor.sh $work"
