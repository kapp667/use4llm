#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/jar-entries.md#layout-refusal
# Claim: model keys: a [release].layout row whose to leaves the zip root is refused by the generator with exit 2 naming release.layout[0]
# Usage: CHECKOUT=<committed checkout> entries-layout-outside-root.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u4.sh"
setup

plant 'p="build/model.toml"; s=open(p).read()
n=s.replace("layout = [", "layout = [{ \"from\" = \"//:README.md\", \"to\" = \"../outside.txt\" }, ", 1)
assert n!=s; open(p,"w").write(n)'
run bz run --config=ci //tools/buildgen; expect_rc 2 "generator on a layout row outside the zip root"
expect_text 'buildgen: refused: release\.layout\[0\]'
ok "refused"
echo "PASS: entries-layout-outside-root"
