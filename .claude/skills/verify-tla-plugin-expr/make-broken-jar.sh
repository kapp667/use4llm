#!/usr/bin/env bash
# Builds a broken variant of the plugin jar, to show that the expression check can fail.
# Usage: make-broken-jar.sh <USE home> <plugin jar> <out jar> [div-floor|mod-sign|bag-union|map-get-defined|powerset-unguarded|quant-undefined]
# `div-floor` (the default) defines the prelude operator UseDiv as TLA+'s `\div`, which rounds toward negative
# infinity. USE's `div` rounds toward zero, so every `div` and `mod` with a negative operand differs.
# `mod-sign` defines UseMod as TLA+'s `%`, which is never negative. USE's `mod` takes the sign of the dividend.
# `bag-union` defines BagUnion as the union of the two domains with a count of 1, a set union, so the counts of an element
# in both operands are not added.
# `map-get-defined` makes MapGet give "a" for a key outside the map, where USE's `get` is undefined.
# `powerset-unguarded` drops the test of PowersetGuard, so TLC computes the 2^17 subsets that USE refuses.
# `quant-undefined` drops the test that makes a quantifier over an undefined collection undefined. TLC then fails on the
# quantifier where USE gives an undefined value (#252). It patches Emitter.java.
# The checkout stays unchanged: the patched class is compiled in a scratch folder and replaces the class in a copy
# of the jar.
set -euo pipefail
if [ "$#" -lt 3 ] || [ "$#" -gt 4 ]; then
	echo "usage: make-broken-jar.sh <USE home> <plugin jar> <out jar> [div-floor|mod-sign|bag-union|map-get-defined|powerset-unguarded|quant-undefined]" >&2
	exit 2
fi
use_home=$(cd "$1" && pwd)
jar=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
out=$(mkdir -p "$(dirname "$3")" && cd "$(dirname "$3")" && pwd)/$(basename "$3")
repo=$(cd "$(dirname "$0")/../../.." && pwd)
variant=${4:-div-floor}
rel=core/Prelude.java
if [ "$variant" = quant-undefined ]; then rel=core/Emitter.java; fi
src=$repo/plugins/TlaPlugin/src/main/java/org/tzi/use/tla/$rel
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
mkdir -p "$scratch/src/$(dirname "$rel")" "$scratch/classes"
patched=$scratch/src/$rel
case "$variant" in
div-floor) sed 's/^\(\t*\)UseDiv(a, b) == .*/\1UseDiv(a, b) == IF b = 0 THEN Undef ELSE a \\\\div b/' "$src" >"$patched" ;;
mod-sign) sed 's/^\(\t*\)UseMod(a, b) == .*/\1UseMod(a, b) == IF b = 0 THEN Undef ELSE a % (IF b > 0 THEN b ELSE -b)/' "$src" >"$patched" ;;
bag-union) sed 's/^\(\t*BagUnion(a, b) == .*|-> \)BagCount(a, x) + BagCount(b, x)\]/\11]/' "$src" >"$patched" ;;
map-get-defined) sed 's/^\(\t*MapGet(m, k) == IF k \\\\in DOMAIN m THEN m\[k\] ELSE \)Undef/\1"a"/' "$src" >"$patched" ;;
powerset-unguarded) sed 's/^\(\t*PowersetGuard(S) == IF \)Cardinality(S) > 16 THEN/\1FALSE THEN/' "$src" >"$patched" ;;
quant-undefined) sed 's/return undef(q.s(), st) ? "(IF (" + set + ") = Undef THEN Undef ELSE " + quant + ")" : quant;/return quant;/' "$src" >"$patched" ;;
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
