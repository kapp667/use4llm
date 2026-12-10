#!/usr/bin/env bash
# Check that tla-pr-target.py refuses a PR to develop, a merge of a PR whose base is not TLA+, and a
# PR created or merged in the frozen kapp667/use4llm-plugins, and lets everything else through. A stub `gh` answers the base of the PR to merge.
# Prints PASS or FAIL per case; exits non-zero on any FAIL. HOOK=<file> tests another copy.
set -u
hook="${HOOK:-$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/tla-pr-target.py}"
stub="$(mktemp -d)"; trap 'rm -rf "$stub"' EXIT
printf '#!/bin/sh\ncase "$*" in *pulls/7*) echo TLA+ ;; *pulls/8*) echo develop ;; *) exit 1 ;; esac\n' >"$stub/gh"
chmod +x "$stub/gh"
fails=0

check() { # <name> <expected: allow|deny> <command>
	local out rc=0 got=allow
	out="$(jq -n --arg c "$3" '{tool_name:"Bash",tool_input:{command:$c},cwd:"."}' |
		PATH="$stub:$PATH" timeout 5 python3 -I "$hook" 2>&1)" || rc=$?
	case "$out" in *'"deny"'*) got=deny ;; esac
	[ "$rc" -eq 0 ] || got="error $rc"
	if [ "$got" = "$2" ]; then echo "PASS $1 ($got)"
	else echo "FAIL $1 ($got, expected $2)"; fails=$((fails + 1)); fi
}

r=repos/kapp667/use4llm
frozen=repos/kapp667/use4llm-plugins
check "PR to develop" deny "gh api -X POST $r/pulls -f base=develop -f head=x -f title='feat: x'"
check "PR to TLA+" allow "gh api -X POST $r/pulls -f base=TLA+ -f head=x -f title='feat: x'"
check "do-not-merge PR to develop" allow "gh api $r/pulls -f base=develop -f head=x -f title='Showcase (do not merge)'"
check "retarget to develop" deny "cd /x && gh api --method PATCH $r/pulls/5 -f base=develop"
check "merge of a TLA+ PR" allow "gh api -X PUT $r/pulls/7/merge -f merge_method=merge"
check "merge of a develop PR" deny "gh api -X PUT $r/pulls/8/merge"
check "PR to TLA+ in the frozen repository" deny "gh api -X POST $frozen/pulls -f base=TLA+ -f head=x -f title='feat: x'"
check "merge in the frozen repository" deny "gh api -X PUT $frozen/pulls/7/merge"
check "read in the frozen repository" allow "gh api $frozen/pulls/7"
check "unrelated Bash" allow "ls -la"
[ "$fails" -eq 0 ]
