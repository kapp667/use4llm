#!/usr/bin/env bash
# Builds a broken variant of the plugin jar, to show that the slice check can fail.
# Usage: make-broken-jar.sh <USE home> <plugin jar> <out jar> [precondition|invariant|owner]
#   precondition (default, claim n-8): a slicer that keeps an operation whose refused precondition it dropped. The
#     operation stays in the slice with no guard, so TLC fires it where USE refuses the call.
#   invariant (claim n-9): a slicer that reports an invariant that reads a removed attribute as translated.
#   owner (claim C16c-1): a lowering that ties a refusal to its element by the site string only, so an invariant and an
#     attribute or operation that print one name leave the refusal on no single element and the slicer refuses the model.
# The checkout stays unchanged: the patched class is compiled in a scratch folder and replaces the class in a copy of the jar.
set -euo pipefail
if [ "$#" -lt 3 ] || [ "$#" -gt 4 ]; then
	echo "usage: make-broken-jar.sh <USE home> <plugin jar> <out jar> [precondition|invariant|owner]" >&2
	exit 2
fi
use_home=$(cd "$1" && pwd)
jar=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
out=$(mkdir -p "$(dirname "$3")" && cd "$(dirname "$3")" && pwd)/$(basename "$3")
variant=${4:-precondition}
repo=$(cd "$(dirname "$0")/../../.." && pwd)
rel=read/slice/Slicer.java
case "$variant" in
precondition)
	edit='s/case REMOVE -> causes.computeIfAbsent(on.element(), k -> new ArrayList<>()).add(on.refusal());/case REMOVE -> { if (on.element().kind() != ElementKind.OPERATION) { causes.computeIfAbsent(on.element(), k -> new ArrayList<>()).add(on.refusal()); } }/'
	;;
invariant)
	edit='s/if (removed.containsKey(e)) {/if (removed.containsKey(e) \&\& !(e instanceof InvariantName)) {/'
	;;
owner)
	rel=read/StateLowering.java
	edit='s/if (owner.isPresent()) {/if (false) {/; s/\.filter(e -> !(e instanceof org.tzi.use.tla.api.InvariantName)).toList();/.toList();/'
	;;
*)
	echo "unknown variant: $variant" >&2
	exit 2
	;;
esac
src=$repo/plugins/TlaPlugin/src/main/java/org/tzi/use/tla/$rel
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
mkdir -p "$scratch/src/$(dirname "$rel")" "$scratch/classes"
patched=$scratch/src/$rel
sed "$edit" "$src" >"$patched"
if cmp -s "$src" "$patched"; then
	echo "the line to break is gone from $rel: update this script" >&2
	exit 1
fi
cls="$jar:$(find "$use_home"/lib -maxdepth 1 -name "*.jar" | tr "\n" ":")"
javac -nowarn -proc:none -cp "$cls" -d "$scratch/classes" "$patched"
cp "$jar" "$out"
(cd "$scratch/classes" && jar uf "$out" org)
echo "broken jar ($variant): $out"
