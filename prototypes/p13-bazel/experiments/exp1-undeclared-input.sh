#!/usr/bin/env bash
# Experiment 1: a test that reads an input it does not declare fails, and passes once the input is declared.
# Also: is a read through an absolute path into the source tree caught?
. "$(dirname "$0")/common.sh"
log=$(mktemp)
step "1a. steps check without use-home.sh in data (undeclared, read by a path relative to steps_check.py)"
bz "$OUT_ROOT" test //prototypes/p13-bazel/experiments:steps_undeclared_test --test_output=all >"$log" 2>&1; echo "exit $?"
digest "$log"; grep -E 'use-home.sh|No such file|FileNotFound|Error' "$log" | head -5
step "1a. the same check with use-home.sh declared (//.claude/skills/verify-tla-plugin-steps:steps_test)"
bz "$OUT_ROOT" test //.claude/skills/verify-tla-plugin-steps:steps_test --nocache_test_results --test_output=all >"$log" 2>&1; echo "exit $?"
digest "$log"; grep -E '^(PASS|FAIL|scope)' "$log"
step "1b. which spawn strategy runs a test action"
bz "$OUT_ROOT" test //prototypes/p13-bazel/experiments:abs_read_test --test_env=ABS_FILE="$PWD/.claude/skills/verify-tla-plugin/scripts/use-home.sh" --nocache_test_results --test_output=all >"$log" 2>&1; echo "exit $?"
digest "$log"; grep -E 'ABS_FILE|READ' "$log" "$(bz "$OUT_ROOT" info bazel-testlogs 2>/dev/null)/prototypes/p13-bazel/experiments/abs_read_test/test.log" | sed "s|$PWD|<repo>|g; s|^[^:]*test.log:|test.log: |" | sort -u
tlog() { cat "$(bz "$OUT_ROOT" info bazel-testlogs 2>/dev/null)/prototypes/p13-bazel/experiments/abs_read_test/test.log" | grep -vE '^exec |^-+$' | sed "s|$PWD|<repo>|g"; }
step "1c. the same absolute read with --sandbox_block_path=<repo> (the whole source tree)"
bz "$OUT_ROOT" test //prototypes/p13-bazel/experiments:abs_read_test --test_env=ABS_FILE="$PWD/.claude/skills/verify-tla-plugin/scripts/use-home.sh" --sandbox_block_path="$PWD" --nocache_test_results >"$log" 2>&1; echo "exit $?"
digest "$log"; echo "test.log:"; tlog
step "1c'. the same absolute read with --sandbox_block_path=<repo>/.claude/skills/verify-tla-plugin/scripts (the one folder)"
bz "$OUT_ROOT" test //prototypes/p13-bazel/experiments:abs_read_test --test_env=ABS_FILE="$PWD/.claude/skills/verify-tla-plugin/scripts/use-home.sh" --sandbox_block_path="$PWD/.claude/skills/verify-tla-plugin/scripts" --nocache_test_results >"$log" 2>&1; echo "exit $?"
digest "$log"; echo "test.log:"; tlog
step "1d. the same absolute read with --experimental_use_hermetic_linux_sandbox"
bz "$OUT_ROOT" test //prototypes/p13-bazel/experiments:abs_read_test --test_env=ABS_FILE="$PWD/.claude/skills/verify-tla-plugin/scripts/use-home.sh" --experimental_use_hermetic_linux_sandbox --nocache_test_results --test_output=all >"$log" 2>&1; echo "exit $?"
digest "$log"; bz "$OUT_ROOT" test //prototypes/p13-bazel/experiments:abs_read_test --test_env=ABS_FILE="$PWD/.claude/skills/verify-tla-plugin/scripts/use-home.sh" --experimental_use_hermetic_linux_sandbox --nocache_test_results --sandbox_debug >"$log" 2>&1
grep -E 'child exited|writable:' "$log" | sed -E "s|$PWD|<repo>|g; s|^[0-9.]+: ||; s|/[^ ]*/sandbox/|<out>/sandbox/|" | head -6
rm -f "$log"
