#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/prototype-ci.md#unlabelable-file
# Claim: B15: a file whose name no label accepts fails the load of //prototypes/use-to-tla with 'invalid label'
# Usage: CHECKOUT=<committed checkout> ci-unlabelable-file.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u5.sh"
setup

run bz query --config=ci '//prototypes/use-to-tla:all'; expect_rc 0 "control: the package loads"; ok "control: the package loads"
plant_fn unlabelable_file
run bz query --config=ci '//prototypes/use-to-tla:all'; [ "$RC" -ne 0 ] || die "the package loads with a colon in a file name"
expect_text 'invalid label'
ok "refused"
echo "PASS: ci-unlabelable-file"
