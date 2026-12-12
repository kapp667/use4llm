#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/jar-entries.md#third-party-fresh
# Claim: A4, A5: a hand edit of build/generated/THIRD-PARTY.txt is found by buildgen check as stale
# Usage: CHECKOUT=<committed checkout> entries-third-party-hand-edit.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u4.sh"
setup

check; expect_rc 0 "control: clean tree: check"; ok "control: clean tree passes"
printf '     (MIT License) planted (org.planted:planted:1.0 - https://example.org)\n' >> "$TREE/build/generated/THIRD-PARTY.txt"
changed; commit_fault
check; expect_rc 1 "check after the fault"
expect_text '^buildgen check: stale: build/generated/THIRD-PARTY\.txt'
ok "refused"
echo "PASS: entries-third-party-hand-edit"
