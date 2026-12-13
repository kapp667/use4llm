#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/faults.md#row-passes
# Claim: B21: a row of faults.tsv whose regex never matches makes //build/faults:all exit 1 naming the patch
# Usage: CHECKOUT=<committed checkout> faults-bad-row.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u6.sh"
setup
# The rows run Bazel with the cut PATH, which the sandbox hides unless it is mounted.
export FAULT_BAZEL_FLAGS="--sandbox_add_mount_pair=$(dirname "$CUT")"

run bz run --config=ci //build/faults:all; expect_rc 0 "control: every row passes"; ok "control"
plant6 bad_faults_row
run bz run --config=ci //build/faults:all; expect_rc 1 "fault: a row never matches"
P=$(sed -n 2p "$TREE/build/faults/faults.tsv" | cut -f1); expect_text "$P"
ok "refused"
echo "PASS: faults-bad-row"
