#!/usr/bin/env bash
# Journey granularity-upward-edge. A change to a plugin reaches no target of //use-core, which sits below every
# plugin in the module graph of build/model.toml, and reaches only the tests that read the plugin. The clean tree
# must pass first. The fault is a filegroup in use-core/BUILD.bazel that lists //plugins/TlaPlugin:TlaPlugin. A
# second fault makes //use-gui read the USE home of both plugins, and the visibility of that home must refuse it.
# Which tests a change to any probe file reruns is the journey rerun-scope of reruns.sh.
# Usage: granularity.sh
. "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
upward() { bz query --noshow_progress "//use-core/... intersect rdeps(//..., //plugins/TlaPlugin:TlaPlugin)" 2>/dev/null; }
out="$(upward)" || fail "the query failed on the clean tree"
[ -z "$out" ] || fail "the clean tree has an upward edge: $out"
# The tests outside the plugin's own package that read the plugin jar: the skills of the plugin, the steps chunks,
# the release checks, the repository input check, the table of the target models and the guide to the plugin in CI.
readers="$(bz query --noshow_progress "tests(rdeps(//..., //plugins/TlaPlugin:TlaPlugin)) except //plugins/TlaPlugin:*" 2>/dev/null)" ||
	fail "the readers query failed on the clean tree"
other="$(grep -vxE '//plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin[a-z-]*|//prototypes/use-to-tla/ci:chunk_[0-9]+|//use-assembly:release_entries_test|//plugins/assembly-checks:it_AssemblyChecksIT|//ci:check_inputs_test|//docs:target_table_test|//plugins/docs/tla-plugin-in-ci:guide_test' <<<"$readers")"
[ -z "$other" ] || fail "a test that does not read the TLA+ plugin reruns on its change: $other"
# A change to one test class reruns that test only, and a change to one skill reruns the check of that skill and the
# repository checks that read every skill. A test suite only names its tests, so it is left out of the query.
reruns() { bz query --noshow_progress "tests(rdeps(//..., $1) except kind(test_suite, //...))" 2>/dev/null; }
out="$(reruns //plugins/TlaPlugin:src/test/java/org/tzi/use/tla/harness/ExprClaimsTest.java)"
[ "$out" = "//plugins/TlaPlugin:it_ExprClaimsTest" ] || fail "a change to ExprClaimsTest reruns: $out"
out="$(reruns //.claude:skills/verify-tla-plugin-expr/expr_check.py | grep -v '^//ci:')"
[ "$out" = "//plugins/TlaPlugin/checks:it_TlaPluginSkillsIT_verify-tla-plugin-expr" ] ||
	fail "a change to the skill verify-tla-plugin-expr reruns: $out"
printf '\nfilegroup(\n    name = "planted_home",\n    srcs = ["//use-assembly:use_home"],\n)\n' >>"$TREE/use-gui/BUILD.bazel"
refused="$(bz build --nobuild //use-gui:planted_home 2>&1)" && { restore; fail "//use-gui read the USE home of both plugins"; }
restore
grep -q "is not visible" <<<"$refused" || fail "the planted reader failed for another reason: $(tail -n 3 <<<"$refused")"
printf '\nfilegroup(\n    name = "planted_edge",\n    srcs = ["//plugins/TlaPlugin:TlaPlugin"],\n)\n' >>"$TREE/use-core/BUILD.bazel"
out="$(upward)"
restore
grep -qx '//use-core:planted_edge' <<<"$out" || fail "the planted edge was not found: $out"
pass "granularity-upward-edge"
