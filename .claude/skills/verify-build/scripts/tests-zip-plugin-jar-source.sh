#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/tests.md#zip-plugin-jar-source
# Claim: A20: a zip whose TlaPlugin.jar comes from another target than the plugin_jar the test names fails AssemblyChecksIT with 'differs from the jar the build made'
# Usage: CHECKOUT=<committed checkout> tests-zip-plugin-jar-source.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u4.sh"
setup

test_ok //plugins/assembly-checks:it_AssemblyChecksIT
plant 'p="use-assembly/BUILD.bazel"; s=open(p).read()
n=s.replace("//plugins/TlaPlugin:TlaPlugin_plugin\"", "//plugins/TlaPlugin:TlaPlugin\"")
assert n!=s; open(p,"w").write(n)'
test_fails //plugins/assembly-checks:it_AssemblyChecksIT 'differs from the jar the build made'
ok "refused"
echo "PASS: tests-zip-plugin-jar-source"
