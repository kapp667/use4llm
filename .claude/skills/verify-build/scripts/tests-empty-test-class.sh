#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/tests.md#empty-test-class
# Claim: A2: a test class with every test method removed fails its target with `junit5_test: no test found in <class>`
# Usage: CHECKOUT=<committed checkout> tests-empty-test-class.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u3.sh"
setup

plant_test_class PlantedEmptyTest "    @Test void works() {}"
regen; commit_fault
test_ok //use-core:unit_PlantedEmptyTest
plant_test_class PlantedEmptyTest ""
changed
test_fails //use-core:unit_PlantedEmptyTest "junit5_test: no test found in org\.tzi\.use\.planted\.PlantedEmptyTest"
ok "refused naming the class"
echo "PASS: tests-empty-test-class"
