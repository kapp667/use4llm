#!/usr/bin/env bash
# Journey: features/sandbox.md#sandbox-off
# Claim: With the hermetic sandbox off the undeclared read succeeds and the probe fails with exit 3, also from a cached PASS (D2, D5), and also without PROBE_SOURCE_ROOT (D6).
# Usage: CHECKOUT=<committed checkout> probe-sandbox-off.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib.sh"
setup
run env PROBE_SOURCE_ROOT="$TREE" USE_BAZEL_VERSION=8.4.2 bash -c 'cd "$0" && bazelisk --output_user_root="$1/bazel" test --config=ci --test_output=all //build/probe:undeclared_read_test' "$TREE" "$ROOT"
expect_rc 0 "clean tree: probe"; expect_text 'PASS: the undeclared read failed with No such file'; ok "clean probe passes"
run env PROBE_SOURCE_ROOT="$TREE" USE_BAZEL_VERSION=8.4.2 bash -c 'cd "$0" && bazelisk --output_user_root="$1/bazel" test --config=ci --test_output=all "${@:2}" //build/probe:undeclared_read_test' "$TREE" "$ROOT" --noexperimental_use_hermetic_linux_sandbox
expect_rc 3 "sandbox off"; expect_text 'FAIL: the undeclared read succeeded'
ok "probe fails with the sandbox off, with the cached PASS present"
run env -u PROBE_SOURCE_ROOT USE_BAZEL_VERSION=8.4.2 bash -c 'cd "$0" && bazelisk --output_user_root="$1/bazel" test --config=ci --test_output=all --noexperimental_use_hermetic_linux_sandbox //build/probe:undeclared_read_test' "$TREE" "$ROOT"
expect_rc 3 "sandbox off, no PROBE_SOURCE_ROOT"; ok "probe fails without PROBE_SOURCE_ROOT too"
echo "PASS: probe-sandbox-off"
