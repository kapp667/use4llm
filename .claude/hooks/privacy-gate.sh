#!/usr/bin/env bash
# PreToolUse hook on Bash. Before a git push, or a gh api call that writes a PR, an issue or a comment,
# a model reads what is about to be published against .claude/skills/privacy-guard/SKILL.md and blocks
# the call on a leak (exit 2, reason on stderr). Before the model, ci/hygiene.sh checks a push and
# ghapi.py checks a post against ci/leak.pattern. It fails closed: when a check cannot run, the call is blocked.
set -uo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
mission="$here/../skills/privacy-guard/SKILL.md"
max_bytes=400000

block() { echo "privacy-guard: $*" >&2; exit 2; }

input="$(cat)"
cmd="$(jq -r '.tool_input.command // empty' <<<"$input")" || block "cannot read the hook input"
content="" what=""

if grep -qE '(^|[^[:alnum:]_-])gh[[:space:]]+api([[:space:]]|$)' <<<"$cmd"; then
	post="$(python3 -I "$here/ghapi.py" <<<"$input")" || block "the gh api call above was refused"
	if [ -n "$post" ]; then
		content="$post"
		what="a gh api call that writes a PR, an issue or a comment"
	fi
fi

if grep -qE '(^|[^[:alnum:]_-])git[[:space:]]+push([[:space:]]|$)' <<<"$cmd"; then
	cwd="$(jq -r '.cwd // empty' <<<"$input")"
	cd "${cwd:-.}" 2>/dev/null || block "cannot enter $cwd"
	base="$(git rev-parse -q --verify '@{upstream}' 2>/dev/null)" ||
		base="$(git merge-base HEAD origin/TLA+ 2>/dev/null)" ||
		base="$(git merge-base HEAD origin/develop 2>/dev/null)" ||
		base="$(git merge-base HEAD origin/HEAD 2>/dev/null)" ||
		block "cannot find what this push adds: no upstream, no origin/TLA+ and no origin/develop"
	if [ -n "$(git rev-list "$base..HEAD")" ]; then
		hygiene="$(git rev-parse --show-toplevel)/ci/hygiene.sh"
		[ -f "$hygiene" ] || hygiene="$here/../../ci/hygiene.sh"
		bash "$hygiene" "$base..HEAD" >&2 || block "ci/hygiene.sh found the problems above in the commits to push"
		# The imported plugin history (ci/imported-plugins-tip) is already public in the frozen
		# kapp667/use4llm-plugins.
		# Skip its commits, and read plugins/ from that tip, so the check reads only what is new.
		tip="$(sed -n 1p "$(git rev-parse --show-toplevel)/ci/imported-plugins-tip" 2>/dev/null)"
		if [ -n "$tip" ] && git cat-file -e "$tip^{commit}" 2>/dev/null && ! git merge-base --is-ancestor "$tip" "$base"; then
			skip=("^$tip") paths=(-- . ':(exclude)plugins')
		else
			skip=() paths=()
		fi
		content="$content${content:+$'\n'}$(
			echo "## Commit messages"
			git log --format='--- commit %h%n%B' "$base..HEAD" "${skip[@]}"
			echo "## Lines added by the diff"
			{
				git diff --unified=0 --no-color "$base..HEAD" "${paths[@]}"
				[ "${#skip[@]}" -eq 0 ] || git diff --unified=0 --no-color "$tip..HEAD" -- plugins
			} | grep -E '^(\+\+\+ |\+)' | grep -v '^+++ /dev/null'
		)"
		what="$what${what:+ and }a git push of the commits $(git rev-parse --short "$base")..$(git rev-parse --short HEAD)"
	fi
fi

[ -n "$content" ] || exit 0
[ "${#content}" -le "$max_bytes" ] || block "$what is larger than $max_bytes bytes; publish it in smaller parts"

prompt="$(
	cat "$mission"
	printf '\n\n# The publication to check: %s\n\n<publication>\n%s\n</publication>\n' "$what" "$content"
)"
answer="$(printf '%s' "$prompt" | timeout 280 claude -p --model sonnet --effort medium --tools "" \
	--setting-sources project --no-session-persistence 2>&1)" || block "the check did not run: $answer"

verdict="$(printf '%s\n' "$answer" | sed -e 's/[[:space:]]*$//' | grep -v '^$' | tail -n 1)"
case "$verdict" in
	PASS) exit 0 ;;
	BLOCK:*) block "${verdict#BLOCK: }" ;;
	*) block "the check gave no verdict line: $answer" ;;
esac
