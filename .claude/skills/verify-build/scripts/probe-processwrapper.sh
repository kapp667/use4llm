#!/usr/bin/env bash
# Journey: features/sandbox.md#processwrapper
# Claim: With --spawn_strategy=processwrapper-sandbox the probe fails with exit 3 (D3).
# Usage: CHECKOUT=<committed checkout> probe-processwrapper.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib.sh"
setup
run env PROBE_SOURCE_ROOT="$TREE" USE_BAZEL_VERSION=8.4.2 bash -c 'cd "$0" && bazelisk --output_user_root="$1/bazel" test --config=ci --test_output=all //build/probe:undeclared_read_test' "$TREE" "$ROOT"
expect_rc 0 "clean tree: probe"; expect_text 'PASS: the undeclared read failed with No such file'; ok "clean probe passes"
run env PROBE_SOURCE_ROOT="$TREE" USE_BAZEL_VERSION=8.4.2 bash -c 'cd "$0" && bazelisk --output_user_root="$1/bazel" test --config=ci --test_output=all "${@:2}" //build/probe:undeclared_read_test' "$TREE" "$ROOT" --spawn_strategy=processwrapper-sandbox
expect_rc 3 "processwrapper-sandbox"; ok "probe fails under the weaker sandbox"
echo "PASS: probe-processwrapper"
