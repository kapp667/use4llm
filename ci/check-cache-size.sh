#!/usr/bin/env bash
# GitHub limits a repository's caches to 10 GB. The disk cache is kept under 3 GiB by its own garbage collection
# (.bazelrc), and this check fails if the two cache folders together are still larger. It prints the size of each
# folder, and it fails with the folder's name when a folder is missing.
# Usage: ci/check-cache-size.sh [<folder>...]   (default: /var/cache/bazel/disk and /var/cache/bazel/repo)
set -uo pipefail

if [ "$#" -eq 0 ]; then
	set -- /var/cache/bazel/disk /var/cache/bazel/repo
fi
limit_kb=3145728
total=0
status=0
for dir in "$@"; do
	if [ ! -d "$dir" ]; then
		echo "the Bazel cache folder $dir is missing" >&2
		status=1
		continue
	fi
	kb=$(du -sk "$dir" | cut -f1) || { echo "cannot measure $dir" >&2; exit 1; }
	echo "$dir: ${kb} KiB"
	total=$((total + kb))
done
[ "$status" -eq 0 ] || exit 1
echo "Bazel caches: ${total} KiB, limit ${limit_kb} KiB (3 GiB)"
[ "$total" -le "$limit_kb" ] || { echo "the Bazel caches exceed 3 GiB" >&2; exit 1; }
