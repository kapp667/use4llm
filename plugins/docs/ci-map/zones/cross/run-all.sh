#!/usr/bin/env bash
# Run each cross-cutting CI command as its workflow step does, under strace and bash -x.
# Usage: run-all.sh <worktree> <raw dir> [name...]
# Each run writes <raw>/<name>/{cmd,stdout,xtrace,strace,exit,seconds}. xtrace reaches child bash
# processes through SHELLOPTS and PS4, so nested scripts are traced too.
set -uo pipefail
wt=$(cd "$1" && pwd); raw=$(mkdir -p "$2" && cd "$2" && pwd); shift 2
since=$(date -u -d '7 days ago' +%Y-%m-%d)
declare -A C=(
	[test-select-checks]='bash ci/test-select-checks.sh'
	[select-checks]='bash ci/select-checks.sh origin/TLA+~10 origin/TLA+'
	[hygiene]='bash ci/hygiene.sh origin/develop..HEAD'
	[check-role-split]='bash ci/check-role-split.sh origin/develop HEAD'
	[tla-base-check]='bash ci/tla-base-check.sh origin/TLA+~10..origin/TLA+'
	[pstack-extends]='python3 ci/pstack-extends.py'
	[test-pstack-extends]='bash ci/test-pstack-extends.sh'
	[test-upstream-intake]='bash ci/test-upstream-intake.sh'
	[test-check-role-split]='bash ci/test-check-role-split.sh'
	[test-ask-only-allowed]='bash .claude/hooks/test-ask-only-allowed.sh'
	[test-privacy-gate]='bash .claude/hooks/test-privacy-gate.sh'
	[test-pstack-acts]='bash .claude/hooks/test-pstack-acts.sh'
	[test-tla-pr-target]='bash .claude/hooks/test-tla-pr-target.sh'
	[verification-sync]='bash ci/verification-sync.sh'
	[plugin-skill-sync]='bash ci/plugin-skill-sync.sh'
	[p2p-selftest]='.claude/skills/verify-prototype-to-production/scripts/selftest.sh'
	[p2p-check-run]='python3 .claude/skills/verify-prototype-to-production/scripts/check-run.py p2p/tla-plugin'
	[upstream-intake-list]='ci/upstream-intake.sh'
	[upstream-watch]="ci/upstream-watch.sh $since"
)
names=("$@"); [ ${#names[@]} -gt 0 ] || names=("${!C[@]}")
for n in "${names[@]}"; do
	d="$raw/$n"; rm -rf "$d"; mkdir -p "$d"; printf '%s\n' "${C[$n]}" >"$d/cmd"
	t0=$EPOCHREALTIME
	(cd "$wt" && env PS4='+ $EPOCHREALTIME ${BASH_SOURCE}:${LINENO} ' SHELLOPTS=xtrace BASH_XTRACEFD=7 \
		strace -f -qq -e trace=openat,execve -o "$d/strace" bash -c "${C[$n]}" >"$d/stdout" 2>&1 7>"$d/xtrace")
	echo $? >"$d/exit"
	awk -v a="$t0" -v b="$EPOCHREALTIME" 'BEGIN{printf "%.2f\n", b-a}' >"$d/seconds"
	printf '%-24s exit %s %6ss\n' "$n" "$(cat "$d/exit")" "$(cat "$d/seconds")"
done
