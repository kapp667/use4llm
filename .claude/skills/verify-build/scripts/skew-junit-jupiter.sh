#!/usr/bin/env bash
# Journey: features/version-skew.md#junit-jupiter-5-11-4
# Claim: C8: junit-jupiter 5.11.4 on use-core's test classpath fails module_policy (b) naming both versions
# Usage: CHECKOUT=<committed checkout> skew-junit-jupiter.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
build_ok //use-core:policy
grep -q 'org.junit.jupiter:junit-jupiter:5.11.4' "$TREE/use-core/BUILD.bazel" && die "use-core already declares 5.11.4: the fault changes nothing"
sed -i -E 's/(org\.junit\.jupiter:junit-jupiter:)[0-9][0-9A-Za-z.-]*/\15.11.4/' "$TREE/use-core/BUILD.bazel"
changed; commit_fault
build_fails //use-core:policy 'org.junit.jupiter:junit-jupiter' '5\.11\.4'
ok "refused naming the coordinate and the versions"
restore
build_ok //use-core:policy
echo "PASS: skew-junit-jupiter"
