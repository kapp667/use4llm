#!/usr/bin/env bash
# Fails when a Maven build left a file outside its target/ folders. Run it in the build's checkout,
# right after the build.
#
# Usage: ci/check-build-writes.sh MARKER [pathspec]...
#   MARKER    a file touched just before the build. A file in /tmp newer than it is a leftover.
#   pathspec  more git pathspecs, such as ':!maven.log' for the log that the job itself writes.
# Checks:
#   tree   git status lists no change and no untracked file. Ignored files, such as target/, pass.
#   prefs  $HOME/.java/.userPrefs/org/tzi/use does not exist. The USE shell writes its preferences
#          there unless the JVM sets -Djava.util.prefs.userRoot.
#   tmp    ${BUILD_TMP:-/tmp} holds no file newer than MARKER, except the JVM files that
#          ci/audit-writes.sh allows: hsperfdata_*, plexus-java_jpms-*, surefire*,
#          scatterzipfragment* and numbered names.
# Exit 0: the build left nothing. Exit 1: each leftover is printed. Exit 2: a missing input.
set -euo pipefail

marker="${1:-}"
if [ -z "$marker" ] || [ ! -e "$marker" ]; then
	echo "check-build-writes: missing input: the marker '$marker'" >&2
	exit 2
fi
shift
git rev-parse --show-toplevel >/dev/null 2>&1 || { echo "check-build-writes: missing input: not in a git checkout" >&2; exit 2; }
tmp="${BUILD_TMP:-/tmp}"

failed=0
tree="$(git status --porcelain --untracked-files=all -- . "$@")"
if [ -n "$tree" ]; then
	echo "check-build-writes: the build changed the working tree:" >&2
	printf '%s\n' "$tree" >&2
	failed=1
fi

prefs="$HOME/.java/.userPrefs/org/tzi/use"
if [ -e "$prefs" ]; then
	echo "check-build-writes: a JVM wrote the USE preferences under $prefs" >&2
	find "$prefs" >&2
	failed=1
fi

# find exits 1 on a folder it cannot read, such as another user's folder on a runner.
left="$(find "$tmp" -mindepth 1 ! -type d -newer "$marker" 2>/dev/null |
	grep -v -E "^${tmp}/(hsperfdata_|plexus-java_jpms-|surefire|scatterzipfragment|[0-9]+$)" || true)"
if [ -n "$left" ]; then
	echo "check-build-writes: the build left files in $tmp:" >&2
	printf '%s\n' "$left" >&2
	failed=1
fi

[ "$failed" -eq 0 ] || exit 1
echo "check-build-writes: the build left no file outside its target/ folders"
