#!/usr/bin/env bash
# Check that tla-pr-target.py refuses a PR to develop, a merge of a PR whose base is not TLA+, and a
# PR created or merged in the frozen kapp667/use4llm-plugins, also through `{owner}/{repo}` from its checkout,
# and lets everything else through. A stub `gh` answers the base of the PR to merge.
# Prints PASS or FAIL per case; exits non-zero on any FAIL. HOOK=<file> tests another copy.
set -u
# Under Bazel the JDK and Python of the build come first on PATH (build/junit/tool_path.sh).
# shellcheck source=/dev/null
[ -z "${JUNIT_TOOLS:-}" ] || . "$TEST_SRCDIR/_main/build/junit/tool_path.sh"
hook="${HOOK:-$(cd "${HOOKS_DIR:-$(dirname "${BASH_SOURCE[0]}")}" && pwd)/tla-pr-target.py}"
stub="$(mktemp -d)"; trap 'rm -rf "$stub"' EXIT
printf '#!/bin/sh\ncase "$*" in *pulls/7*) echo TLA+ ;; *pulls/8*) echo develop ;; *) exit 1 ;; esac\n' >"$stub/gh"
chmod +x "$stub/gh"
git init -q "$stub/plugins" && git -C "$stub/plugins" remote add origin https://github.com/kapp667/use4llm-plugins.git
git init -q "$stub/main" && git -C "$stub/main" remote add origin ssh://github.com/kapp667/use4llm
fails=0

check() { # <name> <expected: allow|deny> <command> [cwd]
	local out rc=0 got=allow
	out="$(jq -n --arg c "$3" --arg d "${4:-.}" '{tool_name:"Bash",tool_input:{command:$c},cwd:$d}' |
		PATH="$stub:$PATH" timeout 5 env -u GH_REPO python3 -I "$hook" 2>&1)" || rc=$?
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
p='repos/{owner}/{repo}'
check "placeholder PR from the frozen checkout" deny "gh api -X POST $p/pulls -f base=TLA+ -f head=x -f title='feat: x'" "$stub/plugins"
check "placeholder PR to TLA+ from use4llm" allow "gh api -X POST $p/pulls -f base=TLA+ -f head=x -f title='feat: x'" "$stub/main"
check "placeholder PR after cd" deny "cd /x && gh api -X POST $p/pulls -f base=TLA+ -f head=x" "$stub/main"
check "unrelated Bash" allow "ls -la"
[ "$fails" -eq 0 ]
