#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/jar-entries.md#lombok-in-plugin-jar
# Claim: A11, R11: Lombok in the deps of the TlaPlugin plugin jar reaches the zip and release_entries_test fails naming lib/plugins/TlaPlugin.jar and lombok/
# Usage: CHECKOUT=<committed checkout> entries-lombok-in-plugin-jar.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u4.sh"
setup

test_ok //use-assembly:release_entries_test
plant 'import re
p="plugins/TlaPlugin/BUILD.bazel"; s=open(p).read()
q=chr(34)
n=re.sub(r"(name = .TlaPlugin_plugin.,\n    deps = \[\n)", lambda m: m.group(1)+"        "+q+"@m2_gui//:org_projectlombok_lombok"+q+",\n", s, count=1)
assert n!=s; open(p,"w").write(n)'
test_fails //use-assembly:release_entries_test 'lib/plugins/TlaPlugin\.jar' 'lombok/'
ok "refused"
echo "PASS: entries-lombok-in-plugin-jar"
