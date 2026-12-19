#!/usr/bin/env bash
# Builds a broken variant of the plugin jar, to show that the refines check can fail.
# Usage: make-broken-jar.sh <USE home> <plugin jar> <out jar> [settings|map-dropped|refusal-off]
# `settings` (the default) makes the atomic module hold every step, as an atomic module that also holds the settings
# steps would: its `Spec` is `[][TRUE]_vars`, so no step violates `Refines`.
# `map-dropped` removes the `WITH` clause of `Abs`, so the atomic module reads the concrete state and not the mapped
# one. `refusal-off` makes ModelAnalysis skip the refusals under refines atomic, which the check does not cover and
# the journey `refines-non-process-step` of verify-tla-plugin does. The checkout stays unchanged: the patched class
# is compiled in a scratch folder and replaces the class in a copy
# of the jar.
set -euo pipefail
if [ "$#" -lt 3 ] || [ "$#" -gt 4 ]; then
	echo "usage: make-broken-jar.sh <USE home> <plugin jar> <out jar> [settings|map-dropped|refusal-off]" >&2
	exit 2
fi
use_home=$(cd "$1" && pwd)
jar=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
out=$(mkdir -p "$(dirname "$3")" && cd "$(dirname "$3")" && pwd)/$(basename "$3")
repo=$(cd "$(dirname "$0")/../../.." && pwd)
variant=${4:-settings}
rel=core/Emitter.java
[ "${4:-}" = refusal-off ] && rel=core/ModelAnalysis.java
src=$repo/plugins/TlaPlugin/src/main/java/org/tzi/use/tla/$rel
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
mkdir -p "$scratch/src/$(dirname "$rel")" "$scratch/classes"
patched=$scratch/src/$rel
case "$variant" in
settings) sed 's/"Spec == \[\]\[Next\]_vars/"Spec == [][TRUE]_vars/' "$src" >"$patched" ;;
map-dropped) sed 's/(with.isEmpty() ? "" : " WITH " + String.join(", ", with))/""/' "$src" >"$patched" ;;
refusal-off) sed 's/if (m.refinement().isEmpty()) {/if (true) {/' "$src" >"$patched" ;;
*) echo "unknown variant: $variant" >&2; exit 2 ;;
esac
if cmp -s "$src" "$patched"; then
	echo "the line to break is gone from $rel: update this script" >&2
	exit 1
fi
cls="$jar:$(find "$use_home"/lib -maxdepth 1 -name "*.jar" | tr "\n" ":")"
javac -nowarn -proc:none -cp "$cls" -d "$scratch/classes" "$patched"
cp "$jar" "$out"
(cd "$scratch/classes" && jar uf "$out" org)
echo "broken jar: $out"
