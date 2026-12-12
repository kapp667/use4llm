#!/usr/bin/env bash
# Journey: features/jar-entries.md#extra-package-info
# Claim: B9: an extra package-info.class in use-core.jar fails release_entries_test
# Usage: CHECKOUT=<committed checkout> entries-extra-package-info.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
P=use-core/src/main/java/org/tzi/use/uml/sys/package-info.java
[ ! -e "$TREE/$P" ] || die "$P exists: pick another package for this fault"
printf '@Deprecated\npackage org.tzi.use.uml.sys;\n' > "$TREE/$P"
changed; commit_fault
run bzt test --config=ci --test_output=all //use-assembly:release_entries_test; [ "$RC" -ne 0 ] || die "passed with an extra package-info.class"
expect_text 'extra.*package-info.class|package-info.class.*extra'
ok "extra entry refused"
echo "PASS: entries-extra-package-info"
