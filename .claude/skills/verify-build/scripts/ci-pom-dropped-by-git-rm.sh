#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/ci-checks.md#upstream-pom-dropped
# Claim: U7 A22: a pick of 4561feb5 resolved with git rm, the model rows untouched, makes //ci:upstream_pom_sync exit 1 and name the dropped change
# Usage: CHECKOUT=<committed checkout> ci-pom-dropped-by-git-rm.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u7.sh"
setup
msg=$(printf 'Do not ship the EPL-2.0 JDT null annotations\n\n(cherry picked from commit %s)\n' "$X")

# Control: the same pick with the table rows at the blobs that X leaves passes and counts both POM changes.
(cd "$TREE" && python3 -I "$HERE/u7-plants.py" table_rows_to_x) || die "the plant table_rows_to_x found no table rows: the file layout differs from this script's"
git -C "$TREE" add -A && git -C "$TREE" commit -q -m "$msg" || die "could not commit the control pick"
run bz run --config=ci //ci:upstream_pom_sync -- HEAD~1..HEAD; expect_rc 0 "control: the correct pick passes"
expect_text '^UPSTREAM POM SYNC OK \(2 POM changes\)$'; ok "control"

# Fault: the pick is an empty commit with the same message, as `git rm` of both POMs leaves it, and the rows stay as they were.
git -C "$TREE" reset -q --hard HEAD~1
git -C "$TREE" commit -q --allow-empty -m "$msg" || die "could not commit the planted pick"
run bz run --config=ci //ci:upstream_pom_sync -- HEAD~1..HEAD; expect_rc 1 "fault: the pick dropped both POM changes"
expect_text "^upstream_pom_sync: [0-9a-f]{12} picks ${X:0:12}, which changes use-core/pom.xml to blob e3d02960b94ecc605bdae90e5136333208c34ef2, but build/model.toml at [0-9a-f]{12} records [0-9a-f]{40}: the upstream POM change was dropped\$"
expect_text "which changes use-gui/pom.xml to blob 0a1e6c32d14d1c82eeba1823ff3a075610108028"
ok "refused"
echo "PASS: ci-pom-dropped-by-git-rm"
