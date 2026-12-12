#!/usr/bin/env bash
# Journey: features/jpms.md#requires-unknown
# Claim: B5: a requires of an unknown module fails the use-core build
# Usage: CHECKOUT=<committed checkout> jpms-requires-unknown.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
build_ok //use-core:use-core
sed -i '0,/^module .*{/s//&\n    requires foo.bar;/' "$TREE/use-core/src/main/java/module-info.java"
changed; commit_fault
build_fails //use-core:use-core 'module not found: foo.bar'
ok "unknown module refused"
restore
build_ok //use-core:use-core
echo "PASS: jpms-requires-unknown"
