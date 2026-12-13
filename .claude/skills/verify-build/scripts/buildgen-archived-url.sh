#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/buildgen-audit.md#archived-repo
# Claim: U8 E11: the archived URL of tla2tools.jar put back in build/model.toml and MODULE.bazel fails buildgen check with the line of each file
# Usage: CHECKOUT=<committed checkout> buildgen-archived-url.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u8.sh"
setup

run bz run --config=ci //tools/buildgen -- check; reap; expect_rc 0 "control: clean tree"; reject_text 'archived-repo'; ok "control"
plant8 archived_url
grep -q "kapp667/use4llm-plugins/releases" "$TREE/build/model.toml" "$TREE/MODULE.bazel" || die "the plant did not reach build/model.toml and MODULE.bazel"
run bz run --config=ci //tools/buildgen -- check; reap; expect_rc 1 "fault: the archived URL"
expect_text '^buildgen check: archived-repo: build/model\.toml: line [0-9]+ names kapp667/use4llm-plugins$'
expect_text '^buildgen check: archived-repo: MODULE\.bazel: line [0-9]+ names kapp667/use4llm-plugins$'
restore
run bz run --config=ci //tools/buildgen -- check; reap; expect_rc 0 "restored tree"
ok "refused"
echo "PASS: buildgen-archived-url"
