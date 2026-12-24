#!/usr/bin/env bash
# Check that ask-only-allowed.py lets through an owner topic that carries a Decide: line, and
# refuses everything else.
# Prints PASS or FAIL per case; exits non-zero on any FAIL.
set -u
# Under Bazel the JDK and Python of the build come first on PATH (build/junit/tool_path.sh).
# shellcheck source=/dev/null
[ -z "${JUNIT_TOOLS:-}" ] || . "$TEST_SRCDIR/_main/build/junit/tool_path.sh"
hook="$(cd "${HOOKS_DIR:-$(dirname "${BASH_SOURCE[0]}")}" && pwd)/ask-only-allowed.py"
fails=0

check() { # <name> <expected exit> <stdin>
	local rc=0
	printf '%s' "$3" | python3 -I "$hook" 2>/dev/null || rc=$?
	if [ "$rc" -eq "$2" ]; then echo "PASS $1 (exit $rc)"
	else echo "FAIL $1 (exit $rc, expected $2)"; fails=$((fails + 1)); fi
}

q() { # <header...>: an AskUserQuestion event with one question per header, each with a Decide: line
	qt "Top up?\\nDecide: section 2, owner topic." "$@"
}

qt() { # <question text> <header...>: the same, with the given question text
	local items="" h text="$1"
	shift
	for h in "$@"; do
		items="$items${items:+,}{\"question\":\"$text\",\"header\":\"$h\",\"options\":[]}"
	done
	printf '{"tool_name":"AskUserQuestion","tool_input":{"questions":[%s]}}' "$items"
}

check allowed 0 "$(q ' budget ')"
check refused 2 "$(q Approach)"
check mixed 2 "$(q Budget Approach)"
check garbage 2 'not json {'
check no-decide-line 2 "$(qt 'Top up?' Budget)"
check decide-mid-line 2 "$(qt 'Top up? Decide: none' Budget)"
[ "$fails" -eq 0 ]
