#!/usr/bin/env bash
# Experiment 3: an incremental build gives the same verdict as a build from an empty output base,
# with a planted fault (the "unchanged" variant of make-broken-jar.sh, applied to the source) and without.
# The repository cache (downloads keyed by sha256) is shared; no disk cache or remote cache is configured.
. "$(dirname "$0")/common.sh"
T=//.claude/skills/verify-tla-plugin-steps:steps_test
src=plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java
log=$(mktemp)
verdict() { echo "exit $1"; digest "$log"; grep -E '^(PASS|FAIL)|^  [0-9]+ x ' "$log" | head -4; }
plant() { sed -i 's/if (!rest.isEmpty()) {/if (false) {/' "$src"; git diff --stat -- "$src"; }
step "3.1 incremental, clean sources (warm output base)"
bz "$OUT_ROOT" test $T --test_output=all >"$log" 2>&1; verdict $?
step "3.2 incremental, planted fault"
plant
bz "$OUT_ROOT" test $T --test_output=all >"$log" 2>&1; verdict $?
step "3.3 full build from an empty output base, planted fault"
rm -rf "$FRESH/a"
bz "$FRESH/a" test $T --test_output=all >"$log" 2>&1; verdict $?
bz "$FRESH/a" shutdown; rm -rf "$FRESH/a"
git checkout -- "$src"
step "3.4 incremental, fault removed"
bz "$OUT_ROOT" test $T --test_output=all >"$log" 2>&1; verdict $?
step "3.5 full build from an empty output base, clean sources"
rm -rf "$FRESH/b"
bz "$FRESH/b" test $T --test_output=all >"$log" 2>&1; verdict $?
bz "$FRESH/b" shutdown; rm -rf "$FRESH/b"
git status --short -- plugins
rm -f "$log"
