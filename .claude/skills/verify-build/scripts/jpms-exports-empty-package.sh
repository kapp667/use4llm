#!/usr/bin/env bash
# Journey: features/jpms.md#exports-empty-package
# Claim: B5: an exports of a package that does not exist fails the use-core build
# Usage: CHECKOUT=<committed checkout> jpms-exports-empty-package.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
build_ok //use-core:use-core
sed -i '0,/^module .*{/s//&\n    exports org.tzi.use.nosuch;/' "$TREE/use-core/src/main/java/module-info.java"
changed; commit_fault
build_fails //use-core:use-core 'package is empty or does not exist: org.tzi.use.nosuch'
ok "empty package refused"
restore
build_ok //use-core:use-core
echo "PASS: jpms-exports-empty-package"
