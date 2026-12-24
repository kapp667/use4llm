#!/usr/bin/env bash
# Builds a broken variant of use-gui.jar, to show that the import check can fail.
# Usage: make-broken-jar.sh <variant> <jar> <out jar>
#   ignored         a failed import returns with no error, so the importing model loads without it
#   uncounted       a failed import of an imported file prints its error but is not counted
#   never-cleaned   a file stays in the set of files in progress after its compilation
#   forgotten       the files that failed are not remembered
#   superclasses    the invariants and constants of the superclasses of an imported class are lost
#   created         those of the classes that its operations create are lost
#   second-level    those of the classes that only a qualified name reaches are lost
#   every-class     every class of the file counts as a class that can have an instance
#   not-refused     an association that the import names without its end classes is dropped with no error
#   link-sets       an association that no import names has no links
#   multiplicities  its multiplicities are not checked
#   constants       the constants of the imported file are lost
#   assumes         the assumes of the imported file are lost
#   equal-names     two classes, data types, enumerations or associations of one name are equal, whatever their file
#   types           two files that declare one type name are not refused
#   link-ends       the links of an object are looked up with the association end of one copy of the file
# The checkout stays unchanged: the patched class is compiled in a scratch folder and replaces the class in a copy
# of the jar.
set -euo pipefail
if [ "$#" -ne 3 ]; then
	echo "usage: make-broken-jar.sh <variant> <jar> <out jar>; the variants are at the top of this file" >&2
	exit 2
fi
jar=$(cd "$(dirname "$2")" && pwd)/$(basename "$2")
out=$(mkdir -p "$(dirname "$3")" && cd "$(dirname "$3")" && pwd)/$(basename "$3")
repo=$(cd "$(dirname "$0")/../../.." && pwd)
file=parser/use/ASTImportStatement.java
case "$1" in
ignored) edit='s/throw importedModelHasErrors();/return;/' ;;
uncounted) file=parser/use/ASTModel.java edit='s/localContext\.reportError(fName, e);/localContext.getErr().println(e.getMessage());/' ;;
never-cleaned) edit='/importContext\.removeModelBeingCompiled(/d' ;;
forgotten) edit='/importContext\.addModelWithErrors(/d' ;;
superclasses) file=uml/mm/ImportedInstances.java edit='/c\.parents()\.forEach(this::add);/d' ;;
created) file=uml/mm/ImportedInstances.java edit='/add(s\.getObjectClass());/d' ;;
second-level) file=uml/mm/MImportedModel.java edit='/i\.addCreatable(creatable, visited)/d' ;;
every-class) file=uml/mm/MImportedModel.java edit='s/creatable\.addAll(getClasses());/creatable.addAll(model.classes());/' ;;
not-refused) edit='/^ *checkIsImported(importedModel, element);/d' ;;
link-sets) file=uml/sys/MSystemState.java edit='s/for(MAssociation assoc : reachableAssociations(fSystem\.model()))/for (MAssociation assoc : fSystem.model().getAssociationsIncludingImports())/' ;;
multiplicities) file=uml/sys/MSystemState.java edit='s/for (MAssociation assoc : reachableAssociations(fSystem\.model()))/for (MAssociation assoc : fSystem.model().getAssociationsIncludingImports())/' ;;
constants) file=uml/mm/MModel.java edit='s/: model\.getConstants())/: List.<String>of())/' ;;
assumes) file=uml/mm/MModel.java edit='s/: model\.getAssumptions())/: List.<String>of())/' ;;
equal-names) file=uml/mm/MClassifierImpl.java edit='s/return super\.equals(obj) && (/return super.equals(obj) \&\& (true || /' ;;
types) file=uml/mm/MModel.java edit='s/ && !other\.equals(type))/ \&\& false)/' ;;
link-ends) file=uml/sys/MLinkSet.java edit='s/e\.end\.equals(end)/e.end == end/' ;;
*) echo "unknown variant: $1" >&2; exit 2 ;;
esac
src=$repo/use-core/src/main/java/org/tzi/use/$file
name=$(basename "$file")
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
mkdir -p "$scratch/src" "$scratch/classes"
sed "$edit" "$src" >"$scratch/src/$name"
if cmp -s "$src" "$scratch/src/$name"; then
	echo "the line to break is gone from $file: update this script" >&2
	exit 1
fi
# The jar does not hold the null annotations of Eclipse.
sed -i '/^import org\.eclipse\.jdt\.annotation\./d; s/@NonNull//g; s/@Nullable//g' "$scratch/src/$name"
javac -nowarn -proc:none -cp "$jar" -d "$scratch/classes" "$scratch/src/$name"
cp "$jar" "$out"
chmod u+w "$out"
(cd "$scratch/classes" && jar uf "$out" org)
echo "broken jar ($1): $out"
