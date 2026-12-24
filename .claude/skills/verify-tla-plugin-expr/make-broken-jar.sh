#!/usr/bin/env bash
# Builds a broken variant of the plugin jar, to show that the expression check can fail.
# Usage: make-broken-jar.sh <USE home> <plugin jar> <out jar> [div-floor|mod-sign|bag-union|map-get-defined|powerset-unguarded|quant-undefined|inv-vars|inv-vars-undef|name-repeats]
# `div-floor` (the default) defines the prelude operator UseDiv as TLA+'s `\div`, which rounds toward negative
# infinity. USE's `div` rounds toward zero, so every `div` and `mod` with a negative operand differs.
# `mod-sign` defines UseMod as TLA+'s `%`, which is never negative. USE's `mod` takes the sign of the dividend.
# `bag-union` defines BagUnion as the union of the two domains with a count of 1, a set union, so the counts of an element
# in both operands are not added.
# `map-get-defined` makes MapGet give "a" for a key outside the map, where USE's `get` is undefined.
# `powerset-unguarded` drops the test of PowersetGuard, so TLC computes the 2^17 subsets that USE refuses.
# `quant-undefined` drops the test that makes a quantifier over an undefined collection undefined. TLC then fails on the
# quantifier where USE gives an undefined value (#252). It patches Emitter.java.
# `inv-vars` does not read the context variables of an invariant, so only `self` is bound, the fault of #305. The
# emitter then refuses the model, because a variable has no binding. It patches StateLowering.java.
# `inv-vars-undef` is `inv-vars` with a variable with no binding written as Undef, so the plugin says nothing and the
# verdicts differ. It patches StateLowering.java and Emitter.java.
# `name-repeats` gives every binding of the generated spec the name `1v`, so the name repeats from one depth of an
# expression to the next (#299). It patches Emitter.java.
# The checkout stays unchanged: the patched classes are compiled in a scratch folder and replace the classes in a copy
# of the jar.
set -euo pipefail
if [ "$#" -lt 3 ] || [ "$#" -gt 4 ]; then
	echo "usage: make-broken-jar.sh <USE home> <plugin jar> <out jar> [div-floor|mod-sign|bag-union|map-get-defined|powerset-unguarded|quant-undefined|inv-vars|inv-vars-undef|name-repeats]" >&2
	exit 2
fi
use_home=$(cd "$1" && pwd)
jar=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
out=$(mkdir -p "$(dirname "$3")" && cd "$(dirname "$3")" && pwd)/$(basename "$3")
repo=$(cd "$(dirname "$0")/../../.." && pwd)
variant=${4:-div-floor}
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
mkdir -p "$scratch/classes"
sources=()
# Patches one source file of the plugin with a sed command, into the scratch folder. A second patch of a file adds to the first.
patch() {
	local rel=$1 edit=$2 src=$repo/plugins/TlaPlugin/src/main/java/org/tzi/use/tla/$1 out_file=$scratch/src/$1
	mkdir -p "$(dirname "$out_file")"
	sed "$edit" "$src" >"$out_file"
	if cmp -s "$src" "$out_file"; then
		echo "the line to break is gone from $rel: update this script" >&2
		exit 1
	fi
	sources+=("$out_file")
}
no_vars='s/if (inv\.hasVar()) {/if (false) {/'
case "$variant" in
div-floor) patch core/Prelude.java 's/^\(\t*\)UseDiv(a, b) == .*/\1UseDiv(a, b) == IF b = 0 THEN Undef ELSE a \\\\div b/' ;;
mod-sign) patch core/Prelude.java 's/^\(\t*\)UseMod(a, b) == .*/\1UseMod(a, b) == IF b = 0 THEN Undef ELSE a % (IF b > 0 THEN b ELSE -b)/' ;;
bag-union) patch core/Prelude.java 's/^\(\t*BagUnion(a, b) == .*|-> \)BagCount(a, x) + BagCount(b, x)\]/\11]/' ;;
map-get-defined) patch core/Prelude.java 's/^\(\t*MapGet(m, k) == IF k \\\\in DOMAIN m THEN m\[k\] ELSE \)Undef/\1"a"/' ;;
powerset-unguarded) patch core/Prelude.java 's/^\(\t*PowersetGuard(S) == IF \)Cardinality(S) > 16 THEN/\1FALSE THEN/' ;;
quant-undefined) patch core/Emitter.java 's/return in(lets, undef(q.s(), st) ? "(IF (" + set + ") = Undef THEN Undef ELSE " + quant + ")" : quant);/return in(lets, quant);/' ;;
inv-vars) patch read/StateLowering.java "$no_vars" ;;
inv-vars-undef)
	patch read/StateLowering.java "$no_vars"
	patch core/Emitter.java 's/throw new PluginError("the variable " + v\.name() + " has no declaration in scope");/return new Loc("Undef", true);/'
	;;
name-repeats) patch core/Emitter.java 's/return st\.ver\.merge("", 1, Integer::sum) + "v";/return "1v";/' ;;
*) echo "unknown variant: $variant" >&2; exit 2 ;;
esac
cls="$jar:$(find "$use_home"/lib -maxdepth 1 -name "*.jar" | tr "\n" ":")"
javac -nowarn -proc:none -cp "$cls" -d "$scratch/classes" "${sources[@]}"
cp "$jar" "$out"
(cd "$scratch/classes" && jar uf "$out" org)
echo "broken jar: $out"
