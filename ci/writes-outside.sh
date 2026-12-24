#!/usr/bin/env bash
# Lists what a job leaves outside Bazel's output tree, and reports what is new (U6, B12).
# Usage: ci/writes-outside.sh snap <file>        write the sorted list of entries to <file>
#        ci/writes-outside.sh diff <before> <after>
# The list holds the tracked and untracked paths of the working tree (git status, ignored files included), the entries
# under ~/.java and the entries of the temporary root to depth 2. The temporary root is $WRITES_OUTSIDE_TMP, or /tmp when
# that variable is unset. diff prints "new entry outside Bazel's output tree: <path>" for each
# path of <after> that <before> lacks, and exits 1 when it printed one. The convenience symlinks bazel-* at the root and
# the paths under $RUNNER_TEMP are not reported.
set -euo pipefail

tmp_root="${WRITES_OUTSIDE_TMP:-/tmp}"

case "${1:-}" in
	snap)
		[ "$#" -eq 2 ] || { sed -n '3,4p' "$0" >&2; exit 2; }
		{
			git status --porcelain --ignored --untracked-files=all | cut -c4-
			[ ! -d "$HOME/.java" ] || find "$HOME/.java" -mindepth 1
			find "$tmp_root" -mindepth 1 -maxdepth 2 2>/dev/null || true
		} | LC_ALL=C sort -u >"$2"
		;;
	diff)
		[ "$#" -eq 3 ] || { sed -n '3,4p' "$0" >&2; exit 2; }
		runner_temp="${RUNNER_TEMP:-}"
		status=0
		while IFS= read -r path; do
			[ "$path" = "$2" ] && continue
			[ "$path" = "$3" ] && continue
			case "$path" in
				bazel-*) [[ "$path" != */* ]] && continue ;;
				# The JVM of the Bazel server and of its workers lists itself here; no script or action writes it.
				"$tmp_root"/hsperfdata_*) continue ;;
			esac
			if [ -n "$runner_temp" ] && { [ "$path" = "$runner_temp" ] || [[ "$path" == "$runner_temp"/* ]]; }; then continue; fi
			echo "new entry outside Bazel's output tree: $path"
			status=1
		done < <(LC_ALL=C comm -13 "$2" "$3" | grep -v '^$' || true)
		exit "$status"
		;;
	*)
		sed -n '3,4p' "$0" >&2
		exit 2
		;;
esac
