#!/usr/bin/env bash
# Check the gh api branch of privacy-gate.sh: a post that holds a local path is refused before the
# model runs, a clean post goes to the model, and a command that publishes nothing passes at once.
# It also checks that the text ghapi.py hands the model names a file by what GitHub receives, never
# by its local path, which is never published.
# A stub `claude` stands in for the model, says PASS, and records each call.
# Prints PASS or FAIL per case; exits non-zero on any FAIL. HOOK=<file> tests another copy.
set -u
# Under Bazel the JDK and Python of the build come first on PATH (build/junit/tool_path.sh).
# shellcheck source=/dev/null
[ -z "${JUNIT_TOOLS:-}" ] || . "$TEST_SRCDIR/_main/build/junit/tool_path.sh"
hook="${HOOK:-$(cd "${HOOKS_DIR:-$(dirname "${BASH_SOURCE[0]}")}" && pwd)/privacy-gate.sh}"
dir="$(mktemp -d)"; trap 'rm -rf "$dir"' EXIT
mkdir "$dir/bin"
printf '#!/bin/sh\ncat >/dev/null; touch "%s/model-ran"; echo PASS\n' "$dir" >"$dir/bin/claude"
chmod +x "$dir/bin/claude"
leak="/ho""me/someone/work/notes.md"   # split so that this file does not match ci/leak.pattern
printf 'Fixes the parser.\nSee %s for the trace.\n' "$leak" >"$dir/leaky.md"
printf 'Fixes the parser.\n' >"$dir/clean.md"
fails=0

check() { # <name> <expected exit> <expected model: ran|skipped> <command>
	local rc=0 model=skipped start=$SECONDS
	rm -f "$dir/model-ran"
	jq -n --arg c "$4" --arg d "$dir" '{tool_name:"Bash",tool_input:{command:$c},cwd:$d}' |
		PATH="$dir/bin:$PATH" timeout 20 "$hook" >/dev/null 2>"$dir/err" || rc=$?
	[ -e "$dir/model-ran" ] && model=ran
	[ "$rc" -eq 2 ] && ! grep -q 'ci/leak.pattern' "$dir/err" && rc="2 for another cause"
	if [ "$rc" = "$2" ] && [ "$model" = "$3" ]; then echo "PASS $1 (exit $rc, model $model, $((SECONDS - start))s)"
	else echo "FAIL $1 (exit $rc, model $model; expected exit $2, model $3): $(head -c 300 "$dir/err")"; fails=$((fails + 1)); fi
}

r=repos/kapp667/use4llm
check "body file with a local path" 2 skipped "gh api -X POST $r/issues -f title=Bug -F body=@leaky.md"
check "inline body with a local path" 2 skipped "gh api $r/issues/3/comments -f body='see $leak'"
check "clean PR" 0 ran "gh api -X POST $r/pulls -f base=TLA+ -f head=x -f title='fix: parser' -F body=@clean.md"
check "clean PATCH of an issue" 0 ran "gh api -X PATCH $r/issues/3 -F body=@clean.md"
check "read-only gh api" 0 skipped "gh api $r/pulls/3 --jq .base.ref"
check "unrelated Bash" 0 skipped "ls -la"

# The body file sits in a folder named by a UUID, as a session folder is. The model must see the
# body and never the path.
uuid="$(python3 -c 'import uuid; print(uuid.uuid4())')"
mkdir "$dir/$uuid"; cp "$dir/clean.md" "$dir/$uuid/body.md"
for form in "-F body=@" "--input "; do
	cmd="gh api -X POST $r/issues -f title=Bug $form$dir/$uuid/body.md"
	out="$(jq -n --arg c "$cmd" --arg d "$dir" '{tool_name:"Bash",tool_input:{command:$c},cwd:$d}' |
		python3 -I "$(dirname "$hook")/ghapi.py")"
	if grep -q 'Fixes the parser' <<<"$out" && ! grep -qF "$uuid" <<<"$out"; then echo "PASS ghapi.py shows $form<file> without its path"
	else echo "FAIL ghapi.py shows $form<file> without its path: $out"; fails=$((fails + 1)); fi
done
[ "$fails" -eq 0 ]
