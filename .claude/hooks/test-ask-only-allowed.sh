#!/usr/bin/env bash
# Check that ask-only-allowed.py lets owner topics through and refuses everything else.
# Prints PASS or FAIL per case; exits non-zero on any FAIL.
set -u
hook="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/ask-only-allowed.py"
fails=0

check() { # <name> <expected exit> <stdin>
	local rc=0
	printf '%s' "$3" | python3 -I "$hook" 2>/dev/null || rc=$?
	if [ "$rc" -eq "$2" ]; then echo "PASS $1 (exit $rc)"
	else echo "FAIL $1 (exit $rc, expected $2)"; fails=$((fails + 1)); fi
}

q() { # <header...>: an AskUserQuestion event with one question per header
	local items="" h
	for h in "$@"; do
		items="$items${items:+,}{\"question\":\"?\",\"header\":\"$h\",\"options\":[]}"
	done
	printf '{"tool_name":"AskUserQuestion","tool_input":{"questions":[%s]}}' "$items"
}

check allowed 0 "$(q ' budget ')"
check refused 2 "$(q Approach)"
check mixed 2 "$(q Budget Approach)"
check garbage 2 'not json {'
[ "$fails" -eq 0 ]
