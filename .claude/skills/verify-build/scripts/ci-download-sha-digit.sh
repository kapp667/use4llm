#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/ci-checks.md#download-checksum
# Claim: A2: one sha256 digit of the shellcheck download changed fails the build of //ci/... with "Checksum was"
# Usage: CHECKOUT=<committed checkout> ci-download-sha-digit.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u6.sh"
setup

run bz build --config=ci //ci/...; expect_rc 0 "control: the clean tree builds //ci/..."; ok "control"
plant6 sha_digit
run bz run --config=ci //tools/buildgen; expect_rc 0 "regenerate"; commit_fault
run bz build --config=ci --lockfile_mode=update //ci/...; expect_rc 1 "fault: the checksum does not match"; expect_text "Checksum was"
ok "refused"
echo "PASS: ci-download-sha-digit"
