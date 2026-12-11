#!/usr/bin/env bash
# Select the pull request checks that the changed files reach, by the rows of ci/check-map.tsv.
# Usage: ci/select-checks.sh <base> <head>
# The changed files are those of git diff <base>...<head>, renames counted as a deletion and an
# addition. Each file takes the targets of the first row whose glob matches it. A file that no row
# matches selects every check. Prints two lines, in the format of $GITHUB_OUTPUT:
#   modules=<the -pl list of Maven modules, empty when none. "." is the root, the parent of every module>
#   tla-prototype=<true|false>
# The light checks always run, so they are not printed. Exits 2 on a row with an unknown target.
# The list also names each module that the modules -amd brings in need. Maven's -am adds only what
# the named modules need, so without them a plugin selection leaves out the other plugin, which
# use-assembly needs, and the build looks for its jar in the repository.
set -euo pipefail

[ "$#" -eq 2 ] || { sed -n '3p' "$0" >&2; exit 2; }
cd "$(dirname "${BASH_SOURCE[0]}")/.."
scripts=" light tla-prototype "

globs=() targets=() n=0
while IFS=$'\t' read -r glob target; do
	n=$((n + 1))
	case "$glob" in '' | '#'*) continue ;; esac
	IFS=, read -ra ts <<<"$target"
	for t in "${ts[@]}"; do
		[[ $scripts == *" $t "* ]] || [ -f "$t/pom.xml" ] ||
			{ echo "ci/check-map.tsv:$n: $t is neither a script check nor a folder with a pom.xml" >&2; exit 2; }
	done
	globs+=("$glob") targets+=("$target")
done <ci/check-map.tsv

changed="$(mktemp)"
trap 'rm -f "$changed"' EXIT
git diff --name-only --no-renames -z "$1...$2" >"$changed"

declare -A selected=()
while IFS= read -r -d '' file; do
	match=all
	for i in "${!globs[@]}"; do
		# shellcheck disable=SC2053 # the right side is the row's glob
		if [[ $file == ${globs[i]} ]]; then match="${targets[i]}"; break; fi
	done
	IFS=, read -ra ts <<<"$match"
	for t in "${ts[@]}"; do selected[$t]=1; done
done <"$changed"

if [ -n "${selected[all]:-}" ]; then
	printf 'modules=.\ntla-prototype=true\n'
	exit 0
fi
modules=()
for t in "${!selected[@]}"; do
	[[ $scripts == *" $t "* ]] || modules+=("$t")
done
# Modules that a dependent of a selected module needs, and that -am -amd leaves out of the reactor.
if [ "${#modules[@]}" -gt 0 ]; then
	mapfile -t needed < <(git ls-files -z -- 'pom.xml' '*/pom.xml' | python3 -I -c '
import sys, xml.etree.ElementTree as ET
ns = {"m": "http://maven.apache.org/POM/4.0.0"}
aid, deps = {}, {}
for pom in sys.stdin.read().split("\0")[:-1]:
    if "/src/" in pom:
        continue
    root = ET.parse(pom).getroot()
    d = pom[: -len("/pom.xml")] if "/" in pom else "."
    aid[root.findtext("m:artifactId", namespaces=ns)] = d
    deps[d] = {x.findtext("m:artifactId", namespaces=ns)
               for x in root.findall("m:dependencies/m:dependency", ns)
               if x.findtext("m:groupId", namespaces=ns) == "org.tzi.use"}
deps = {d: {aid[a] for a in v if a in aid} for d, v in deps.items()}
users = {}
for d, v in deps.items():
    for n in v:
        users.setdefault(n, set()).add(d)
def close(start, edges):
    seen, todo = set(start), list(start)
    while todo:
        for n in edges.get(todo.pop(), ()):
            if n not in seen:
                seen.add(n)
                todo.append(n)
    return seen
sel = set(sys.argv[1:])
reactor = close(sel, deps) | close(sel, users)
for m in sorted(close(reactor, deps) - reactor):
    print(m)
' "${modules[@]}")
	modules+=("${needed[@]}")
fi
echo "modules=$(printf '%s\n' "${modules[@]}" | sort | paste -sd, -)"
if [ -n "${selected[tla-prototype]:-}" ]; then echo tla-prototype=true; else echo tla-prototype=false; fi
