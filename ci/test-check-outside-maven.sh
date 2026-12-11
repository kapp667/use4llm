#!/usr/bin/env bash
# Prove that ci/check-outside-maven.py fails on an unlisted action and on a stale row.
# On a temp copy, it adds an unlisted run step to the light job of pr.yml, then adds back the
# Checkstyle step that gate.sh dropped, then removes the listed step "Test the hooks". The test
# passes only when the check passes on the clean copy and exits 1 on each broken copy, naming
# the step. PYTHON names the interpreter with PyYAML, python3 by default.
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."
python="${PYTHON:-python3}"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
fresh() {
	rm -rf "$tmp/repo"
	mkdir -p "$tmp/repo/ci" "$tmp/repo/.github" "$tmp/repo/plugins/TlaPlugin"
	cp ci/check-outside-maven.py ci/outside-maven.tsv "$tmp/repo/ci/"
	cp -R .github/workflows "$tmp/repo/.github/"
	cp plugins/TlaPlugin/gate.sh "$tmp/repo/plugins/TlaPlugin/"
}
# expect_fail <case> <text the output must hold>
expect_fail() {
	local out
	if out="$("$python" "$tmp/repo/ci/check-outside-maven.py" 2>&1)"; then
		echo "FAIL: $1: the check exits 0"
		exit 1
	fi
	grep -qF "$2" <<<"$out" || { echo "FAIL: $1: no error names $2"; printf '%s\n' "$out"; exit 1; }
	echo "PASS: $1"
}

fresh
"$python" "$tmp/repo/ci/check-outside-maven.py" >/dev/null || { echo "FAIL: the check fails on the clean copy"; exit 1; }

pr="$tmp/repo/.github/workflows/pr.yml"
sed -i 's/^      - name: Test the hooks$/      - name: Run a new script\n        run: bash ci\/new.sh\n\n&/' "$pr"
expect_fail "unlisted run step" "job light, step Run a new script: runs outside Maven"

fresh
sed -i 's/^step_ok planted-checkstyle$/&\nstep_ok checkstyle/' "$tmp/repo/plugins/TlaPlugin/gate.sh"
expect_fail "unlisted gate.sh step" "job -, step checkstyle: runs outside Maven"

fresh
sed -i '/^      - name: Test the hooks$/,/^$/d' "$pr"
expect_fail "stale row" "job light, step Test the hooks: names no step"
