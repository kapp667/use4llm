#!/usr/bin/env bash
# Builds a broken variant of the plugin jar, to show that the slice check can fail.
# Usage: make-broken-jar.sh <USE home> <plugin jar> <out jar> [precondition|invariant|owner|negate|existential]
#   precondition (default, claim n-8): a slicer that keeps an operation whose refused precondition it dropped. The
#     operation stays in the slice with no guard, so TLC fires it where USE refuses the call.
#   invariant (claim n-9): a slicer that reports an invariant that reads a removed attribute as translated.
#   owner (claim C16c-1): a lowering that ties a refusal to its element by the site string only, so an invariant and an
#     attribute or operation that print one name leave the refusal on no single element and the slicer refuses the model.
#   negate (claim n-12): an emitter that binds the negation of a Boolean argument, so the edge that is labelled with TRUE
#     runs the body of FALSE and USE ends in another state.
#   existential (claim n-13): an emitter that keeps the existential form for a step with a parameter, so the label of each
#     edge carries no argument.
# The checkout stays unchanged: the patched class is compiled in a scratch folder and replaces the class in a copy of the jar.
set -euo pipefail
if [ "$#" -lt 3 ] || [ "$#" -gt 4 ]; then
	echo "usage: make-broken-jar.sh <USE home> <plugin jar> <out jar> [precondition|invariant|owner|negate|existential]" >&2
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
negate)
	rel=core/Emitter.java
	pairs='st.locals.put(p.getKey(), new Loc(x, false));|||st.locals.put(p.getKey(), new Loc(domain.contains("TRUE") ? "(~" + x + ")" : x, false));'
	;;
existential)
	rel=core/Emitter.java
	pairs='s.append(n).append("(").append(args).append(") == ").append(String.join(" /\\ ", parts)).append('"'"'\n'"'"');|||s.append(n).append(" == ").append(bound).append("(").append(String.join(" /\\ ", parts)).append(")\n");
return "(" + bound + n + "(" + args + "))";|||return n;'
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
if [ -n "${pairs:-}" ]; then
	# Exact text replacements, one `old|||new` pair per line pair, for edits that sed cannot quote.
	PAIRS=$pairs python3 -I -c '
import os, sys
text = open(sys.argv[1], encoding="utf-8").read()
for old, new in (p.split("|||") for p in os.environ["PAIRS"].split("\n")):
	text = text.replace(old, new)
open(sys.argv[2], "w", encoding="utf-8").write(text)' "$src" "$patched"
else
	sed "$edit" "$src" >"$patched"
fi
if cmp -s "$src" "$patched"; then
	echo "the line to break is gone from $rel: update this script" >&2
	exit 1
fi
cls="$jar:$(find "$use_home"/lib -maxdepth 1 -name "*.jar" | tr "\n" ":")"
javac -nowarn -proc:none -cp "$cls" -d "$scratch/classes" "$patched"
cp "$jar" "$out"
(cd "$scratch/classes" && jar uf "$out" org)
echo "broken jar ($variant): $out"
