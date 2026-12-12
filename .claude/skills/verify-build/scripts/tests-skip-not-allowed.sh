#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/tests.md#skip-not-allowed
# Claim: A3: an assumeTrue(false) test not in allowed_skips fails with `junit5_test: skipped and not in allowed_skips: [<class>#<method>]`, and passes once listed
# Usage: CHECKOUT=<committed checkout> tests-skip-not-allowed.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u3.sh"
setup

plant_test_class PlantedSkipTest "    @Test void skipped() { Assumptions.assumeTrue(false); }"
regen; commit_fault
test_fails //use-core:unit_PlantedSkipTest "junit5_test: skipped and not in allowed_skips: \[org\.tzi\.use\.planted\.PlantedSkipTest#skipped\]"
ok "refused naming class and method"
sed -i "0,/^upstream_pom = .*/s//&\nallowed_skips = [\"org.tzi.use.planted.PlantedSkipTest#skipped\"]/" "$TREE/build/model.toml"
changed; regen
test_ok //use-core:unit_PlantedSkipTest
echo "PASS: tests-skip-not-allowed"
