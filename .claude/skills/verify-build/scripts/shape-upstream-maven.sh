#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/outside-bazel.md#upstream-maven-call
# Claim: U7 B6: a Maven call in upstream-intake.yml fails //ci:workflow_shape_test with upstream-intake.yml:<line>: calls Maven
# Usage: CHECKOUT=<committed checkout> shape-upstream-maven.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u7.sh"
setup

shape_ok
plant7 mvn_in_intake
shape_fails "upstream-intake\.yml:[0-9]+: calls Maven"
ok "refused"
echo "PASS: shape-upstream-maven"
