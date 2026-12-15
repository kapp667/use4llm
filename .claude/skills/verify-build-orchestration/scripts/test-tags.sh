#!/usr/bin/env bash
# Journeys unsandboxed-is-uncached and uncached-declared, on the tags of the tests
# (https://bazel.build/versions/8.4.2/reference/be/common-definitions#common.tags).
# unsandboxed-is-uncached: a test that runs outside the sandbox (tag local, no-sandbox or host) can read a file it does
#   not declare, so a cached green could ignore a change to that file. Such a test must also carry `external`.
# uncached-declared: a check that does not depend on the diff runs on every push. Each test tagged `external`, and
#   each target that a workflow starts with `bazel run`, must be the carrier of a [[gate]] row of build/model.toml
#   with a decision, which states when it runs and why.
# The fault of each journey adds a tag to //ci:role_split_test.
# Usage: test-tags.sh unsandboxed | declared
. "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
q() { bz query --noshow_progress "$1" 2>/dev/null; }
tag() { sed -i "/name = \"role_split_test\"/,/^)/ s/tags = \[\"gate-pr\"\]/tags = [\"gate-pr\", \"$1\"]/" "$TREE/ci/BUILD.bazel"; }
unsandboxed() { q "attr(tags, '\b(local|no-sandbox|host)\b', tests(//...)) except attr(tags, '\bexternal\b', tests(//...))"; }
# Each uncached check with no [[gate]] row that names it as carrier and gives a decision.
undeclared() {
	local carriers
	carriers="$(awk '/^\[\[/{g = ($0 == "[[gate]]"); c = ""; d = ""} g && /^carrier *=/{c = $0} g && /^decision *=/{d = $0}
		g && c != "" && d != "" {gsub(/^carrier *= *"|"$/, "", c); print c; c = ""}' "$TREE/build/model.toml")"
	{
		q "attr(tags, '\bexternal\b', tests(//...))" | sed 's/$/ (tag external)/'
		grep -hoE 'bazel run( --[^ ]+)* //[^ ]+' "$TREE"/.github/workflows/*.yml | awk '{print $NF " (bazel run in a workflow)"}' | sort -u
	} | while read -r label why; do
		grep -qxF "$label" <<<"$carriers" || echo "$label $why"
	done
}
case "${1:-}" in
unsandboxed)
	tag no-sandbox
	out="$(unsandboxed)"
	restore
	grep -qx '//ci:role_split_test' <<<"$out" || fail "the planted no-sandbox tag was not found: $out"
	echo "planted fault caught: //ci:role_split_test tagged no-sandbox"
	out="$(unsandboxed)"
	[ -z "$out" ] || fail "tests that run outside the sandbox and can be cached:"$'\n'"$out"
	pass "unsandboxed-is-uncached"
	;;
declared)
	tag external
	out="$(undeclared)"
	restore
	grep -q '^//ci:role_split_test (tag external)$' <<<"$out" || fail "the planted external tag was not found: $out"
	echo "planted fault caught: //ci:role_split_test tagged external"
	out="$(undeclared)"
	[ -z "$out" ] || fail "checks that run on every push with no [[gate]] row to say when and why:"$'\n'"$out"
	pass "uncached-declared"
	;;
*) sed -n '11p' "$0" >&2; exit 2 ;;
esac
