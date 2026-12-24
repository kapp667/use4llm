#!/usr/bin/env bash
# Prove that ci/pstack-extends.py fails on a broken copy of the use-mode skill.
# On a temp copy, it breaks the first line of playbooks/fix.md and removes
# skills/poteto-mode/playbooks/shipping.md from the manifest. It passes only when
# the check passes on the clean copy, then exits non-zero on the broken copy and
# names both faults.
set -euo pipefail
# Under Bazel the JDK and Python of the build come first on PATH (build/junit/tool_path.sh).
# shellcheck source=/dev/null
[ -z "${JUNIT_TOOLS:-}" ] || . "$TEST_SRCDIR/_main/build/junit/tool_path.sh"

cd "$(dirname "${BASH_SOURCE[0]}")/.."
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
mkdir -p "$tmp/ci" "$tmp/.claude/skills"
cp ci/pstack-extends.py "$tmp/ci/"
cp -R .claude/skills/use-mode "$tmp/.claude/skills/"
skill="$tmp/.claude/skills/use-mode"
gone=skills/poteto-mode/playbooks/shipping.md

python3 "$tmp/ci/pstack-extends.py" >/dev/null || { echo "FAIL: the check fails on the clean copy"; exit 1; }

sed -i '1s/.*/Extends nothing./' "$skill/playbooks/fix.md"
grep -vxF "$gone" "$skill/reference/pstack-files.txt" >"$tmp/manifest"
mv "$tmp/manifest" "$skill/reference/pstack-files.txt"

if out="$(python3 "$tmp/ci/pstack-extends.py")"; then
	echo "FAIL: the check exits 0 on the broken copy"
	exit 1
fi
fail=0
grep -qF ".claude/skills/use-mode/playbooks/fix.md:1:" <<<"$out" || { echo "FAIL: no error names the broken first line"; fail=1; }
grep -qF "$gone is not in" <<<"$out" || { echo "FAIL: no error names the path missing from the manifest"; fail=1; }
[ "$fail" -eq 0 ] || { printf '%s\n' "$out"; exit 1; }
echo "PASS: the check names the broken first line and the missing manifest path"
