#!/usr/bin/env bash
# Checks that a second build of the whole tree runs no action (U6, B15).
# Usage: ci/noop-build.sh [bazel build flags]
# Builds //... twice with the same flags. The second summary passes when it says "0 total actions", or when its process
# line names nothing but "internal" and "action cache hit": Bazel counts its own bookkeeping as one internal action
# even when nothing runs. Any other runner, such as linux-sandbox, fails the check with exit 1.
set -uo pipefail

bazel build "$@" //... || { echo "noop-build: the first build failed" >&2; exit 1; }
out="$(bazel build "$@" //... 2>&1)" || { echo "$out"; echo "noop-build: the second build failed" >&2; exit 1; }
if grep -Eq 'Build completed.*, 0 total actions' <<<"$out"; then
	echo "noop-build: the second build ran no action"
	exit 0
fi
line="$(grep -E '^INFO: .*process(es)?: ' <<<"$out" | tail -n 1)"
if [ -z "$line" ]; then
	echo "noop-build: no process summary line in the second build" >&2
	exit 1
fi
names="$(sed -E -e 's/.*process(es)?: //' -e 's/\.$//' -e 's/([0-9]),([0-9])/\1\2/g' <<<"$line" |
	tr ',' '\n' | sed -E -e 's/^ *[0-9]+ //' -e 's/ *$//')"
if grep -Evxq 'internal|action cache hit' <<<"$names"; then
	echo "$line"
	echo "noop-build: the no-op build ran actions" >&2
	exit 1
fi
echo "noop-build: the second build ran no action ($line)"
