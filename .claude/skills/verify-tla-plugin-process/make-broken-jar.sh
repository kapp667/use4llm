#!/usr/bin/env bash
# Builds a broken variant of the plugin jar, to show that the process check can fail.
# Usage: make-broken-jar.sh <USE home> <plugin jar> <out jar> [terminating|await|either|branch-await|with-await|return-done|choice-call|enabled-first|enabled-true|enabled-outside]
# `terminating` (the default) leaves `Terminating` out of `Next`: a run whose processes are all done has no step, so
# TLC reports a deadlock on every run that ends. `await` drops the await of a process step, so a blocked process
# steps. `either` keeps only the first branch of an either, `branch-await` drops the await that opens an either
# branch, `with-await` drops the await that opens a with body and `return-done` sends the return of a procedure to the
# end of the process instead of the label after the call. `choice-call` removes the refusal of a procedure call inside
# an either or a with, in BodyLowering. `enabled-first` makes ENABLED read only the first step of the process (the
# step `Acq` of the toys in enabled/) instead of the disjunction of its steps. `enabled-true` writes TRUE for ENABLED,
# and `enabled-outside` drops the refusal of oclIsEnabled() outside an invariant, in ExprLowering. The checkout stays unchanged: the patched class is compiled in a scratch folder and replaces the class in a
# copy of the jar.
set -euo pipefail
if [ "$#" -lt 3 ] || [ "$#" -gt 4 ]; then
	echo "usage: make-broken-jar.sh <USE home> <plugin jar> <out jar> [terminating|await|either|branch-await|with-await|return-done|choice-call|enabled-first|enabled-true|enabled-outside]" >&2
	exit 2
fi
use_home=$(cd "$1" && pwd)
jar=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
out=$(mkdir -p "$(dirname "$3")" && cd "$(dirname "$3")" && pwd)/$(basename "$3")
repo=$(cd "$(dirname "$0")/../../.." && pwd)
variant=${4:-terminating}
rel=core/Emitter.java
[ "$variant" = choice-call ] && rel=read/BodyLowering.java
[ "$variant" = enabled-outside ] && rel=read/ExprLowering.java
src=$repo/plugins/TlaPlugin/src/main/java/org/tzi/use/tla/$rel
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
mkdir -p "$scratch/src/$(dirname "$rel")" "$scratch/classes"
patched=$scratch/src/$rel
case "$variant" in
terminating) sed '/actionNames.add("Terminating");/d' "$src" >"$patched" ;;
await) awk '/String await = step.await\(\).map\(e -> truth\(e, st\)/ && !done { print "\t\t\tString await = \"\";"; done = 1; next } { print }' "$src" >"$patched" ;;
either) sed 's/for (Ir.Branch b : e.branches()) {/for (Ir.Branch b : e.branches().subList(0, 1)) {/' "$src" >"$patched" ;;
branch-await) sed 's/String await = b.await().map(x -> truth(x, st) + " \/\\\\ ").orElse("");/String await = "";/' "$src" >"$patched" ;;
return-done) sed 's/next.put(c.rec() + "_pc", head + ".pc");/next.put(c.rec() + "_pc", quote("Done"));/' "$src" >"$patched" ;;
with-await) sed 's/String await = w.await().map(x -> truth(x, inner) + " \/\\\\ ").orElse("");/String await = "";/' "$src" >"$patched" ;;
choice-call) sed 's/if (callsProcedure(body)) {/if (false \&\& callsProcedure(body)) {/' "$src" >"$patched" ;;
enabled-true) sed 's/case Ir.EnabledOf en -> "(ENABLED " + base(en.process()) + "(" + ex(en.receiver(), st) + "))";/case Ir.EnabledOf en -> "TRUE";/' "$src" >"$patched" ;;
enabled-outside) sed 's/if (name.equals("oclIsEnabled")) {/if (false \&\& name.equals("oclIsEnabled")) {/' "$src" >"$patched" ;;
enabled-first) sed 's/"(ENABLED " + base(en.process()) + "("/"(ENABLED " + base(en.process()) + "_Acq("/' "$src" >"$patched" ;;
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
