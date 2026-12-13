#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/outside-bazel.md#maven-call
# Claim: B8/E1: a re-added ./mvnw step fails with "pr.yml:<line>: calls Maven"
# Usage: CHECKOUT=<committed checkout> shape-mvn-readded.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u6.sh"
setup

shape_ok
plant6 mvn_readded
shape_fails "pr\.yml:[0-9]+: calls Maven"
ok "refused"
echo "PASS: shape-mvn-readded"
