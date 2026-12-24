#!/usr/bin/env bash
# Lints the scripts of ci with the pinned shellcheck and ruff, and with shellcheck the scripts that a user copies from
# the TLA+ guide. Bazel runs it as //ci:lint_test, with both tools from the download rows of build/model.toml.
# SHELLCHECK and RUFF are runfiles paths.
# Exits 1 when a tool finds a problem, or when ci holds no script.
set -euo pipefail
cd "$TEST_SRCDIR/_main"
mapfile -t sh < <(find -L ci -name '*.sh' | sort)
mapfile -t py < <(find -L ci -name '*.py' | sort)
if [ $((${#sh[@]} + ${#py[@]})) -eq 0 ]; then
	echo "lint: no files" >&2
	exit 1
fi
status=0
# A pattern that matches no file reaches shellcheck as written, and shellcheck fails on it.
sh+=(plugins/docs/tla-plugin-in-ci/example/*.sh)
if [ "${#sh[@]}" -gt 0 ]; then "$TEST_SRCDIR/$SHELLCHECK" "${sh[@]}" || status=1; fi
if [ "${#py[@]}" -gt 0 ]; then "$TEST_SRCDIR/$RUFF" check --no-cache "${py[@]}" || status=1; fi
exit "$status"
