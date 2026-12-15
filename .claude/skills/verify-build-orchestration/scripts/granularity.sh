#!/usr/bin/env bash
# Journey granularity-upward-edge. A change to a plugin reaches no target of //use-core, which sits below every
# plugin in the module graph of build/model.toml. The clean tree must pass first. The fault is a filegroup in
# use-core/BUILD.bazel that lists //plugins/TlaPlugin:TlaPlugin. Which tests a change reruns is the journey
# rerun-scope of reruns.sh.
# Usage: granularity.sh
. "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
upward() { bz query --noshow_progress "//use-core/... intersect rdeps(//..., //plugins/TlaPlugin:TlaPlugin)" 2>/dev/null; }
out="$(upward)" || fail "the query failed on the clean tree"
[ -z "$out" ] || fail "the clean tree has an upward edge: $out"
printf '\nfilegroup(\n    name = "planted_edge",\n    srcs = ["//plugins/TlaPlugin:TlaPlugin"],\n)\n' >>"$TREE/use-core/BUILD.bazel"
out="$(upward)"
restore
grep -qx '//use-core:planted_edge' <<<"$out" || fail "the planted edge was not found: $out"
pass "granularity-upward-edge"
