#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/ci-checks.md#upstream-pom-unmapped
# Claim: U7 A11: import-pom of a POM change outside the closed mapping list exits 2, names its XPath and leaves the model as it was; a comment-only change moves only the row
# Usage: CHECKOUT=<committed checkout> ci-import-pom-unmapped.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u7.sh"
setup
cd "$TREE" || die "no clone"

# Control: a comment-only change is mapped, so it moves the table row and nothing else.
blob=$(python3 -I "$HERE/u7-plants.py" edited_pom comment) || die "could not build the control blob"
run bz run --config=ci //tools/buildgen -- import-pom use-core/pom.xml "$blob"; reap; expect_rc 0 "control: a comment changes nothing but the row"
[ "$(git diff --numstat -- build/model.toml | cut -f1,2)" = "$(printf '1\t1')" ] || die "control: build/model.toml changed more than the row: $(git diff --numstat -- build/model.toml)"
git checkout -q -- . && git clean -qfd; ok "control"

blob=$(python3 -I "$HERE/u7-plants.py" edited_pom artifact) || die "could not build the planted blob"
run bz run --config=ci //tools/buildgen -- import-pom use-core/pom.xml "$blob"; reap; expect_rc 2 "fault: another artifactId"
expect_text '^buildgen: refused: use-core/pom.xml /project/artifactId\[1\]: outside the closed mapping list$'
[ -z "$(git status --porcelain)" ] || die "fault: a refused import wrote files: $(git status --porcelain)"
ok "refused"
echo "PASS: ci-import-pom-unmapped"
