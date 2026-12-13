#!/usr/bin/env bash
# Journey: features/provided-scope.md#lombok-on-runtime-classpath
# Claim: C7: Lombok added to TlaPlugin's deps fails module_policy (b)
# Usage: CHECKOUT=<committed checkout> provided-lombok-runtime.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
build_ok //plugins/TlaPlugin:policy
perl -0pi -e 's/(name = "TlaPlugin",.*?deps = \[\n)/$1        "\@m2_gui\/\/:org_projectlombok_lombok",\n/s' "$TREE/plugins/TlaPlugin/BUILD.bazel"
changed; commit_fault
build_fails //plugins/TlaPlugin:policy 'extra on runtime classpath: org.projectlombok:lombok:1.18.42'
ok "refused as stated"
restore
build_ok //plugins/TlaPlugin:policy
echo "PASS: provided-lombok-runtime"
