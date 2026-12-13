#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/outside-bazel.md#setup-differs
# Claim: B7: a Bazelisk sha256 changed in full.yml only fails with "setup steps of full.yml:full differ from pr.yml:ci"
# Usage: CHECKOUT=<committed checkout> shape-bazelisk-sha-differs.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u6.sh"
setup

shape_ok
plant6 bazelisk_sha_in_full
shape_fails "setup steps of full\.yml:full differ from pr\.yml:ci"
ok "refused"
echo "PASS: shape-bazelisk-sha-differs"
