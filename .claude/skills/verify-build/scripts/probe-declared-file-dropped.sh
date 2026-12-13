#!/usr/bin/env bash
# Journey: features/sandbox.md#declared-file-dropped
# Claim: With declared.txt dropped from the probe's data the probe fails with exit 3 (D4).
# Usage: CHECKOUT=<committed checkout> probe-declared-file-dropped.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib.sh"
setup
run env PROBE_SOURCE_ROOT="$TREE" USE_BAZEL_VERSION=8.4.2 bash -c 'cd "$0" && bazelisk --output_user_root="$1/bazel" test --config=ci --test_output=all //build/probe:undeclared_read_test' "$TREE" "$ROOT"
expect_rc 0 "clean tree: probe"; expect_text 'PASS: the undeclared read failed with No such file'; ok "clean probe passes"
python3 - "$TREE/build/probe/BUILD.bazel" <<'PY'
import re, sys
p = sys.argv[1]
s = open(p).read()
t = re.sub(r'\s*"[^"]*declared\.txt",?', "", s, count=1)
open(p, "w").write(t)
PY
changed
commit_fault
run env PROBE_SOURCE_ROOT="$TREE" USE_BAZEL_VERSION=8.4.2 bash -c 'cd "$0" && bazelisk --output_user_root="$1/bazel" test --config=ci --test_output=all "${@:2}" //build/probe:undeclared_read_test' "$TREE" "$ROOT"
expect_rc 3 "declared file dropped"; ok "probe fails when its declared file is not in data"
restore
echo "PASS: probe-declared-file-dropped"
