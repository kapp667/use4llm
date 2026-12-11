#!/usr/bin/env bash
# Run fixed diffs through ci/select-checks.sh and compare each selection with its expected one.
# Usage: ci/test-select-checks.sh
# Each case is a commit object on top of HEAD that changes the files it names. The commits are
# built with a scratch index, so the work tree, the index and the refs stay as they are.
# Prints PASS or FAIL per case, then ALL SELECT CASES PASS. Exits 1 if a case fails.
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."
# A CI runner has no git identity, and git commit-tree needs one.
export GIT_AUTHOR_NAME=select-test GIT_AUTHOR_EMAIL=select-test@localhost
export GIT_COMMITTER_NAME=select-test GIT_COMMITTER_EMAIL=select-test@localhost
index="$(mktemp)"
trap 'rm -f "$index"' EXIT
blob="$(echo 'a line no check expects' | git hash-object -w --stdin)"
bad=0

# commit_with <file>...: HEAD with each file given a new content. A file named old=>new is renamed.
commit_with() {
	GIT_INDEX_FILE="$index" git read-tree HEAD
	for f in "$@"; do
		case "$f" in
		*'=>'*) local from="${f%%=>*}" to="${f##*=>}"
			GIT_INDEX_FILE="$index" git update-index --add --cacheinfo "100644,$(git rev-parse "HEAD:$from"),$to"
			GIT_INDEX_FILE="$index" git update-index --force-remove "$from" ;;
		*) GIT_INDEX_FILE="$index" git update-index --add --cacheinfo "100644,$blob,$f" ;;
		esac
	done
	echo "case" | git commit-tree "$(GIT_INDEX_FILE="$index" git write-tree)" -p HEAD
}

# check <name> <expected modules> <tla-prototype> <file>...
check() {
	local name="$1" want got
	want="$(printf 'modules=%s\ntla-prototype=%s' "$2" "$3")"
	shift 3
	got="$(bash ci/select-checks.sh HEAD "$(commit_with "$@")")"
	if [ "$got" = "$want" ]; then
		echo "PASS $name"
	else
		echo "FAIL $name"; diff <(echo "$want") <(echo "$got") | sed 's/^/  /' || true; bad=1
	fi
}

main=use-core/src/main/java/module-info.java
tla=plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/Always.java
mv=plugins/ModelValidator/trunk/src/org/tzi/use/kodkod/UseKodkodModelValidator.java
git cat-file -e "HEAD:$main" && git cat-file -e "HEAD:$tla" && git cat-file -e "HEAD:$mv"

check "Markdown only: the light checks" "" false prototypes/use-to-tla/README.md
check "a use-core source: every plugin, its checks, the oracle, the USE skills and the prototype" \
	plugins/ModelValidator/oracle,plugins/use-skill-checks,use-core true "$main"
# -am -amd on the plugin alone brings in use-assembly, which needs the ModelValidator, but -am does not
# reach it from the plugin. The selection names it, so a cache without its jar still builds.
check "a TLA+ plugin source: the plugin, and the ModelValidator that use-assembly needs" \
	plugins/ModelValidator,plugins/TlaPlugin false "$tla"
check "a verify-tla-plugin-steps file: the TLA+ plugin checks" plugins/TlaPlugin/checks false \
	.claude/skills/verify-tla-plugin-steps/SKILL.md
check "an unknown path: every check, the ModelValidator oracle included" . true no-such-folder/file.txt
check "a ModelValidator source: the plugin, the oracle, and the TLA+ plugin that use-assembly needs" \
	plugins/ModelValidator,plugins/ModelValidator/oracle,plugins/TlaPlugin false "$mv"
check "an oracle script: the oracle, and the journeys whose judge reads it" \
	plugins/ModelValidator/checks,plugins/ModelValidator/oracle false ci/oracle/run.sh
check "a verify-goto file: the USE skill checks" plugins/use-skill-checks false .claude/skills/verify-goto/SKILL.md
check "the jar source check: the assembly checks" plugins/assembly-checks false ci/check-jar-source.sh
check "a use-core source renamed to Markdown: its old path counts" \
	plugins/ModelValidator/oracle,plugins/use-skill-checks,use-core true \
	"$main=>notes.md"

# Each tracked POM selects its own module, so a new module without a row of ci/check-map.tsv fails
# here instead of selecting every check. The root and the fork parent, plugins/, which every module
# inherits, select every check.
poms=0
while IFS= read -r pom; do
	poms=$((poms + 1))
	dir="$(dirname "$pom")"
	got="$(bash ci/select-checks.sh HEAD "$(commit_with "$pom")" | sed -n 's/^modules=//p')"
	case "$dir" in
	. | plugins) want=. ok=$(if [ "$got" = . ]; then echo y; fi) ;;
	*) want="a list with $dir" ok=$(if [[ ,$got, == *",$dir,"* ]]; then echo y; fi) ;;
	esac
	if [ -n "$ok" ]; then
		echo "PASS $pom selects its module"
	else
		echo "FAIL $pom selects modules=$got, expected $want"; bad=1
	fi
done < <(git ls-tree -r --name-only HEAD | grep -E '(^|/)pom\.xml$' | grep -v -E '(^|/)src/')
[ "$poms" -gt 0 ] || { echo "FAIL git lists no tracked pom.xml"; bad=1; }

# Each row of ci/check-map.tsv matches a tracked file, so a row left behind by a deleted file fails
# here instead of selecting nothing.
mapfile -t files < <(git ls-tree -r --name-only HEAD)
rows=0 dead=0
while IFS=$'\t' read -r glob _; do
	case "$glob" in '' | '#'*) continue ;; esac
	rows=$((rows + 1)) hit=
	for f in "${files[@]}"; do
		# shellcheck disable=SC2053 # the right side is the row's glob
		if [[ $f == $glob ]]; then hit=y; break; fi
	done
	[ -n "$hit" ] || { echo "FAIL ci/check-map.tsv row $glob matches no tracked file"; dead=1; bad=1; }
done <ci/check-map.tsv
[ "$rows" -gt 0 ] || { echo "FAIL ci/check-map.tsv has no row"; bad=1; }
[ "$dead" -eq 1 ] || [ "$rows" -eq 0 ] || echo "PASS each of the $rows rows of ci/check-map.tsv matches a tracked file"

[ "$bad" -eq 0 ] || exit 1
echo "ALL SELECT CASES PASS"
