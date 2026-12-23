#!/usr/bin/env bash
# Builds a broken variant of the plugin jar, to show that a check of undefined values and preconditions can fail.
# Usage: make-broken-jar.sh <USE home> <plugin jar> <out jar> <variant>
# `field-defined`: a field of a tuple is never undefined.
# `element-defined`: the variable of an iterator is never undefined.
# `excludes-strict`: `excludes` on an undefined collection is undefined, not false.
# `formula-negation`: a part of an `oclIsEnabled()` formula is false when it is not true.
# `query-no-assert`: a query operator has no precondition.
# `let-unforced`: a `let` value that can stop TLC is not evaluated when the body does not read it.
# `init-no-pre`: the precondition of the init operation is not read.
# `procedure-no-pre`: a procedure call has no precondition guard.
# `record-not-reset`: the first step of a reused call record keeps the declared variables of the call before.
# `label-rule-ignored`: the labelling rules that USE applies to a procedure are not applied.
# `backslash`: a backslash in a string literal is not doubled.
# The checkout stays unchanged: the patched classes are compiled in a scratch folder and replace the classes in a copy
# of the jar.
set -euo pipefail
if [ "$#" -ne 4 ]; then
	echo "usage: make-broken-jar.sh <USE home> <plugin jar> <out jar> <variant>" >&2
	exit 2
fi
use_home=$(cd "$1" && pwd)
jar=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
out=$(mkdir -p "$(dirname "$3")" && cd "$(dirname "$3")" && pwd)/$(basename "$3")
repo=$(cd "$(dirname "$0")/../../.." && pwd)
variant=$4
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
mkdir -p "$scratch/classes"
sources=()
# Patches one source file of the plugin with a sed command, into the scratch folder.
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
case "$variant" in
field-defined) patch core/Emitter.java 's/case Ir\.FieldRead x -> May\.BOTH;/case Ir.FieldRead x -> May.NEITHER;/' ;;
element-defined) patch core/Emitter.java 's/new Loc(bound, may(range, st)\.elems())/new Loc(bound, false)/' ;;
excludes-strict) patch core/Emitter.java 's/case EXCLUDES -> "FALSE";/case EXCLUDES -> "Undef";/' ;;
formula-negation) patch core/Emitter.java 's/case Ir\.Holds h -> "((" + ex(h\.expr(), st) + ") = FALSE)";/case Ir.Holds h -> "(~" + truth(h.expr(), st) + ")";/' ;;
query-no-assert) patch core/Emitter.java 's/String body = checks\.isEmpty() ? value : .*;$/String body = value;/' ;;
let-unforced) patch core/Emitter.java 's/(stops(value) ? "(CASE " + name/(false ? "(CASE " + name/' ;;
init-no-pre) patch read/StateLowering.java 's/checked(asserts(ref, op), /checked(java.util.List.of(), /' ;;
procedure-no-pre) patch core/Emitter.java 's/^\(\t*\)pres(q, call, st)\.ifPresent(guards::add);$/\1\/\/ broken: no precondition guard/' ;;
record-not-reset) patch core/Emitter.java 's/filter(f -> !r\.params()\.containsKey(f))\.forEach/filter(f -> false).forEach/' ;;
label-rule-ignored) patch read/StateLowering.java 's/if (rule != null) {/if (false) {/' ;;
backslash) patch core/Emitter.java 's/text\.replace("\\\\", "\\\\\\\\")/text.replace("\\\\", "\\\\")/' ;;
*) echo "unknown variant: $variant" >&2; exit 2 ;;
esac
cls="$jar:$(find "$use_home"/lib -maxdepth 1 -name "*.jar" | tr "\n" ":")"
javac -nowarn -proc:none -cp "$cls" -d "$scratch/classes" "${sources[@]}"
cp "$jar" "$out"
chmod u+w "$out"
(cd "$scratch/classes" && jar uf "$out" org)
echo "broken jar: $out"
