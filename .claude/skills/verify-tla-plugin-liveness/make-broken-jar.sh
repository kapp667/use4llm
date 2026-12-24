#!/usr/bin/env bash
# Builds a broken variant of the plugin jar, to show that the liveness check can fail.
# Usage: make-broken-jar.sh <USE home> <plugin jar> <out jar> [wf|sf]
#   wf (default): an emitter that drops WF: the weak fairness conjunct of Spec becomes WF_vars(FALSE /\ A), never enabled.
#   sf: an emitter that lowers strong fairness as weak fairness.
# The checkout stays unchanged: the patched class is compiled in a scratch folder and replaces the class in a copy of the jar.
set -euo pipefail
if [ "$#" -lt 3 ] || [ "$#" -gt 4 ]; then
	echo "usage: make-broken-jar.sh <USE home> <plugin jar> <out jar> [wf|sf]" >&2
	exit 2
fi
use_home=$(cd "$1" && pwd)
jar=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
out=$(mkdir -p "$(dirname "$3")" && cd "$(dirname "$3")" && pwd)/$(basename "$3")
variant=${4:-wf}
repo=$(cd "$(dirname "$0")/../../.." && pwd)
rel=core/Emitter.java
case "$variant" in
wf) edit='s|: "WF_vars("|: "WF_vars(FALSE /\\\\ "|' ;;
sf) edit='s/f.getValue() == org.tzi.use.tla.api.Fairness.STRONG ?/false ?/' ;;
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
