#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/tests.md#archunit-empty-tree
# Claim: C8: an empty class tree fails the ArchUnit test, it never passes
# Usage: CHECKOUT=<committed checkout> tests-archunit-empty-tree.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u3.sh"
setup

test_ok //plugins/TlaPlugin:it_ArchitectureTest
F=plugins/TlaPlugin/src/test/java/org/tzi/use/tla/arch/ArchitectureTest.java
# the class tree is a jar under Bazel (the importJar branch); plant the empty tree in both branches
sed -i -e "s|importPath(root)|importPath(java.nio.file.Files.createTempDirectory(\"empty\"))|" -e "s|importJar(jar)|importPath(java.nio.file.Files.createTempDirectory(\"empty\"))|" "$TREE/$F"
changed; commit_fault
test_fails //plugins/TlaPlugin:it_ArchitectureTest "the shell is in the import"
ok "refused"
echo "PASS: tests-archunit-empty-tree"
