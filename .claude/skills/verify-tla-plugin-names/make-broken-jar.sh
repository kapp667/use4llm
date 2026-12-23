#!/usr/bin/env bash
# Builds a broken variant of the plugin jar, to show that the check of names can fail.
# Usage: make-broken-jar.sh <USE home> <plugin jar> <out jar> <variant>
# `name-taken`: a name that is taken is given again.
# `pc-text`: the program counter value of a label is its text.
# `label-origin`: a label of the model does not carry its origin.
# `copy-names`: a copy of the state has its own set of names.
# `param-defined`: a parameter of a call record counts as defined although a statement assigns it.
# `cfg-word-invariant`: an invariant may have the name of a word of the configuration file.
# `constants-all-cfg`: a constant goes into the cfg whatever its name is.
# `keyword-missing`: the list of the words of TLA+ lacks one, LAMBDA.
# `cfg-word-missing`: the list of the words of the configuration file lacks one, _POSSIBLE.
# `attribute-keyword`: an attribute may not have the name of a word of TLA+.
# `model-name-unchecked`: the name of the model is not checked.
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
name-taken) patch core/Emitter.java 's/for (int i = 1; !take\.test(name); i++) {/for (int i = 1; !take.test(name) \&\& false; i++) {/
	s/} while (top\.contains(name) || !st\.taken\.add(name));/} while (false);/' ;;
pc-text) patch core/Emitter.java 's/return quote(pcs\.computeIfAbsent(owner + " " + label, k -> unused(label\.name(), values(owner)::add)));/return quote(label.name());/' ;;
label-origin) patch read/BodyLowering.java 's/getName(), true)/getName(), false)/g' ;;
copy-names) patch core/Emitter.java 's/St c = before();$/St c = new St(new java.util.HashSet<>(taken), new java.util.HashMap<>(ver));/' ;;
param-defined) patch core/Emitter.java 's/assigned\.contains(f)));$/!r.params().containsKey(f)));/' ;;
cfg-word-invariant) patch core/Names.java 's/if (inCfg(inv\.name())) {$/if (true) {/' ;;
constants-all-cfg) patch core/Emitter.java 's/return Names\.inCfg(c\.name()) \&\& inCfg(c\.value());$/return inCfg(c.value());/' ;;
keyword-missing) patch core/Names.java 's/"LAMBDA", //' ;;
cfg-word-missing) patch core/Names.java 's/"_POSSIBLE", //' ;;
attribute-keyword) patch core/Names.java 's/(checkRaw \&\& OWN\.contains(raw))/(checkRaw \&\& (OWN.contains(raw) || KEYWORDS.contains(raw)))/' ;;
model-name-unchecked) patch core/Names.java 's/if (!word(m\.useName()) || NO_MODULE\.contains(m\.useName())) {$/if (false) {/' ;;
*) echo "unknown variant: $variant" >&2; exit 2 ;;
esac
cls="$jar:$(find "$use_home"/lib -maxdepth 1 -name "*.jar" | tr "\n" ":")"
javac -nowarn -proc:none -cp "$cls" -d "$scratch/classes" "${sources[@]}"
cp "$jar" "$out"
chmod u+w "$out"
(cd "$scratch/classes" && jar uf "$out" org)
echo "broken jar: $out"
