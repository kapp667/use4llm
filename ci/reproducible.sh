#!/usr/bin/env bash
# Checks that two cold builds of HEAD give the same release zip and the same module jars (U6, B19).
# Usage: ci/reproducible.sh [bazel build flags]   (for example --config=ci)
# Each build runs on its own `git archive` export of HEAD, with its own --output_user_root and a new empty --disk_cache,
# so no action result passes from one build to the other. The two builds share only the repository cache that the flags
# name. The script compares the sha256 of use-assembly's zip and of the jar of each module, and exits 1 naming each
# artifact that differs or is missing from one build.
set -uo pipefail

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
root="$(git rev-parse --show-toplevel)"

hashes() { # <tree> -> "<sha256>  <path relative to bazel-bin>" for each artifact
	local bin="$1/bazel-bin"
	(cd "$bin" && {
		find -L use-assembly -maxdepth 1 -name '*.zip'
		find -L . -mindepth 2 -maxdepth 2 -name '*.jar' ! -name '*-hjar.jar' ! -name '*-ijar.jar' | sed 's|^\./||'
	} | LC_ALL=C sort | xargs -r sha256sum)
}

for n in a b; do
	mkdir -p "$work/$n/tree" "$work/$n/disk"
	git -C "$root" archive HEAD | tar -x -C "$work/$n/tree"
	(cd "$work/$n/tree" && bazel --output_user_root="$work/$n/root" build "$@" --disk_cache="$work/$n/disk" \
		//use-assembly:release_zip) || { echo "reproducible: build $n failed" >&2; exit 1; }
	hashes "$work/$n/tree" >"$work/$n.sha256"
	if [ ! -s "$work/$n.sha256" ]; then
		echo "reproducible: build $n produced no zip and no jar" >&2
		exit 1
	fi
	# Frees the disk before the second cold build.
	bazel --output_user_root="$work/$n/root" shutdown >/dev/null 2>&1 || true
done

status=0
while read -r sum path; do
	other="$(awk -v p="$path" '$2 == p {print $1}' "$work/b.sha256")"
	if [ "$other" != "$sum" ]; then
		echo "reproducible: $path differs between the two builds (${sum:0:12} against ${other:-missing})"
		status=1
	fi
done <"$work/a.sha256"
while read -r _ path; do
	grep -q "  $path\$" "$work/a.sha256" || { echo "reproducible: $path is missing from the first build"; status=1; }
done <"$work/b.sha256"
[ "$status" -eq 0 ] && echo "reproducible: $(wc -l <"$work/a.sha256") artifacts are identical"
exit "$status"
