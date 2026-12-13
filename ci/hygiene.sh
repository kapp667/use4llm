#!/usr/bin/env bash
# Check three mistakes that keep coming back, and print one line per violation:
#   (a) a commit message in the range names a private session (a session trailer or link);
#   (b) a journey's judge.args does not parse as shell quoting (xargs -a, as ci/gate.sh reads it);
#   (c) a file changed in the range has mixed line endings, or switched CRLF <-> LF from the base;
#   (d) a tracked file at the head of the range matches ci/leak.pattern (vendored pugixml and the
#       three upstream USE files that name their authors' paths or addresses excluded);
#   (e) use-gui/src/main/resources/bin/use gets CR bytes at the head of the range when it is checked
#       out with core.autocrlf=true, as the Windows release runner does;
#   (f) a workflow asks actions/setup-java for a distribution other than temurin;
#   (g) use-assembly/src/assembly/assembly.xml does not give the bin/ launchers fileMode 0755, so the
#       release archives built on the Windows runner ship bin/use without its exec bit;
#   (h) a script under docs/js names a CSV file that docs/ does not hold.
# Commits reachable from the hash in ci/imported-plugins-tip are skipped in (a), and a file of that
# commit is judged in (c) against its imported version, so only changes made after the import count.
# Usage: ci/hygiene.sh [<range>] [--journeys <dir>]   (range defaults to origin/develop..HEAD)
# Exits 0 only when nothing was found.
set -uo pipefail
# A Bazel binary has a runfiles tree next to it (https://bazel.build/versions/8.4.2/extending/rules#runfiles_location); a call by path has none.
if [ -z "${BUILD_WORKSPACE_DIRECTORY:-}" ] && [ -d "$0.runfiles" ]; then echo "${0##*/}: run me with bazel run" >&2; exit 2; fi

range=origin/develop..HEAD; journeys=
while [ "$#" -gt 0 ]; do
	case "$1" in
		--journeys) journeys="${2:?--journeys needs a folder}"; shift 2 ;;
		-h|--help) sed -n '2,14p' "$0"; exit 0 ;;
		*) range="$1"; shift ;;
	esac
done
cd "${BUILD_WORKSPACE_DIRECTORY:-$(dirname "${BASH_SOURCE[0]}")/..}" || exit 1
bad=0
say() { echo "HYGIENE: $*"; bad=1; }

case "$range" in *..*) ;; *) echo "range must be <base>..<head>, got $range" >&2; exit 2 ;; esac
from="${range%%..*}"; to="${range##*..}"; to="${to:-HEAD}"
base="$(git merge-base "$from" "$to")" || { echo "no merge base for $range" >&2; exit 2; }
tip="$(tr -d '[:space:]' < ci/imported-plugins-tip 2>/dev/null || true)"
[ -z "$tip" ] || git rev-parse --verify -q "$tip^{commit}" >/dev/null || { echo "ci/imported-plugins-tip: $tip is not a commit" >&2; exit 2; }

# (a) session trailers or links in commit messages
for c in $(git rev-list "$range" ${tip:+"^$tip"}); do
	if git show -s --format=%B "$c" | grep -qiE 'claude\.ai/code/session_[A-Za-z0-9]+'; then
		say "commit $(git rev-parse --short "$c") message holds a session trailer or link"
	fi
done

# (b) judge.args files parse with xargs and have no unpaired quote on any line
if [ -n "$journeys" ]; then
	while IFS= read -r -d '' f; do
		if ! xargs -a "$f" printf '%s\n' >/dev/null 2>&1; then
			say "$f does not parse with xargs -a (check its quotes and backslashes)"
		elif ! awk '{ q=""; for (i=1;i<=length($0);i++) { ch=substr($0,i,1)
				if (q=="") { if (ch=="\\") i++; else if (ch=="\x27"||ch=="\"") q=ch }
				else if (ch==q) q=""; else if (q=="\"" && ch=="\\") i++ }
				if (q!="") exit 1 }' "$f"; then
			say "$f has an unpaired quote"
		fi
	done < <(find "$journeys" -name judge.args -type f -print0)
fi

# (c) line endings of text files changed in the range
endings() { # prints crlf, lf, mixed or none for the blob on stdin
	LC_ALL=C awk '{ if (sub(/\r$/,"")) c++; else l++ } END { if (c&&l) print "mixed"; else if (c) print "crlf"; else if (l) print "lf"; else print "none" }'
}
declare -A since_import=()   # paths that differ from the imported tip
if [ -n "$tip" ]; then while IFS= read -r p; do since_import[$p]=1; done < <(git diff --name-only --no-renames "$tip" "$to"); fi
while IFS=$'\t' read -r added _ path; do
	[ "$added" = "-" ] && continue   # binary
	[ -n "$tip" ] && [ -z "${since_import[$path]:-}" ] && continue   # same blob as imported
	from_rev="$base"
	if [ -n "$tip" ] && ! git cat-file -e "$base:$path" 2>/dev/null && git cat-file -e "$tip:$path" 2>/dev/null; then from_rev="$tip"; fi
	now="$(git show "$to:$path" | endings)"
	if [ "$now" = mixed ]; then
		# a file already mixed at the base is not this range's doing
		if git cat-file -e "$from_rev:$path" 2>/dev/null && [ "$(git show "$from_rev:$path" | endings)" = mixed ]; then continue; fi
		say "$path has mixed line endings"; continue
	fi
	if git cat-file -e "$from_rev:$path" 2>/dev/null; then
		was="$(git show "$from_rev:$path" | endings)"
		if [ "$was" != "$now" ] && [ "$was" != none ] && [ "$now" != none ] && [ "$was" != mixed ]; then
			say "$path switched line endings from $was to $now"
		fi
	fi
done < <(git diff --numstat --diff-filter=AM "$base" "$to")

# (d) tracked files at the head that hold a local path, a session id or an address (ci/leak.pattern)
while IFS= read -r hit; do
	say "${hit#"$to":} holds a local path, a session id or an address"
done < <(git grep -nIE -f ci/leak.pattern "$to" -- . ':!ci/leak.pattern' ':!prototypes/use-to-tla/ci/save-unit.py' \
	':!plugins/Monitor/Adapter/CLR/trunk/dotnet/Src/Tools/pugixml' \
	':!manual/main.md' ':!use-gui/src/it/resources/testfiles/shell/t051.use' | sed 's/noreply@anthropic\.com//g' | grep -E -f ci/leak.pattern | cut -c1-240)

# (e) the launcher script is exported with LF under core.autocrlf=true, which .gitattributes must ensure
if [ "$(git -c core.autocrlf=true archive "$to" -- use-gui/src/main/resources/bin/use | tar -xO | grep -c $'\r')" -gt 0 ]; then
	say "use-gui/src/main/resources/bin/use gets CRLF under core.autocrlf=true; .gitattributes must give it eol=lf"
fi

# (f) AdoptOpenJDK publishes no JDK after 16; the fork's workflows use Temurin
while IFS= read -r hit; do
	say "${hit#"$to":} asks setup-java for a distribution other than temurin"
done < <(git grep -nE '^[[:space:]]*distribution:' "$to" -- '.github/workflows/*.yml' '.github/workflows/*.yaml' \
	| grep -vE "distribution:[[:space:]]*['\"]?temurin['\"]?[[:space:]]*$")

# (g) a Windows checkout has no exec bit, so the archive mode of the launchers must not come from the file.
# A tree with no assembly.xml builds no archive, so the rule skips it.
if git cat-file -e "$to:use-assembly/src/assembly/assembly.xml" 2>/dev/null \
	&& ! git show "$to:use-assembly/src/assembly/assembly.xml" | awk '
	/<fileSet>/ { b = "" } { b = b $0 }
	/<\/fileSet>/ && b ~ /<outputDirectory>bin<\/outputDirectory>/ && b ~ /<fileMode>0755<\/fileMode>/ { ok = 1 }
	END { exit !ok }'; then
	say "use-assembly/src/assembly/assembly.xml gives the bin fileSet no fileMode 0755"
fi

# (h) every CSV path that a docs script fetches is a file under docs/
while IFS= read -r ref; do
	git cat-file -e "$to:docs/$ref" 2>/dev/null || say "a script under docs/js fetches docs/$ref, which does not exist"
done < <(git grep -hoE "['\"][^'\"]+\.csv['\"]" "$to" -- 'docs/js/*.js' | tr -d "'\"" | sort -u)

[ "$bad" -eq 0 ] && echo "HYGIENE OK"
exit "$bad"
