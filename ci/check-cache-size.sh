#!/usr/bin/env bash
# GitHub limits a repository's caches to 10 GB. This script holds the one limit of this repository: the disk cache and
# the repository cache together stay within 3 GiB. Bazel never collects the repository cache, so the disk cache gets
# what the repository cache and a rounding allowance leave, and the "Shrink" step of pr.yml sets Bazel's disk cache garbage collection to the
# cap that --disk-cap-kb prints. The check fails if the two cache folders together are still larger. It prints the size
# of each folder, and it fails with the folder's name when a folder is missing.
# Usage: ci/check-cache-size.sh [<folder>...]   (default: /var/cache/bazel/disk and /var/cache/bazel/repo)
#        ci/check-cache-size.sh --disk-cap-kb [<repository cache folder>]
#            prints the size in KiB that the disk cache may have, which is the limit minus the repository cache
#            and 5 percent of the limit
set -uo pipefail

limit_kb=3145728
if [ "${1:-}" = "--disk-cap-kb" ]; then
	repo=${2:-/var/cache/bazel/repo}
	[ -d "$repo" ] || { echo "the Bazel cache folder $repo is missing" >&2; exit 1; }
	repo_kb=$(du -sk "$repo" | cut -f1) || { echo "cannot measure $repo" >&2; exit 1; }
	# Bazel's collection counts file bytes and du counts disk blocks, so the cap leaves 5 percent of the limit for the rounding.
	cap_kb=$((limit_kb - repo_kb - limit_kb / 20))
	[ "$cap_kb" -gt 0 ] || { echo "the repository cache $repo (${repo_kb} KiB) alone exceeds 3 GiB" >&2; exit 1; }
	echo "$cap_kb"
	exit 0
fi
if [ "$#" -eq 0 ]; then
	set -- /var/cache/bazel/disk /var/cache/bazel/repo
fi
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
