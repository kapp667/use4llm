#!/usr/bin/env bash
# Journey: features/buildgen-audit.md#pom-re-added
# Claim: A pom.xml added back fails buildgen check as maven-file (B22).
# Usage: CHECKOUT=<committed checkout> buildgen-pom-re-added.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib.sh"
setup
check; expect_rc 0 "clean U1 tree: check"; ok "clean tree passes"
printf "<project/>\n" > "$TREE/pom.xml"
commit_fault
check; expect_rc 1 "check after the fault"
expect_text '^buildgen check: maven-file: pom.xml'
ok "check refuses with maven-file: pom.xml"
restore
check; expect_rc 0 "check after restoring"; ok "restored tree passes"
echo "PASS: buildgen-pom-re-added"
