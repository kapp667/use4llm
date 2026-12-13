#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/gate-levels.md#gate-full-no-row
# Claim: A24/F1: chunk_0 re-tagged gate-full with no [[gate]] row makes gate_levels exit 1 naming chunk_0
# Usage: CHECKOUT=<committed checkout> gate-full-without-row.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u6.sh"
setup

gate_levels_run; expect_rc 0 "control: the clean tree has valid gate levels"; ok "control"
plant6 chunk0_gate_full
gate_levels_run; expect_rc 1 "fault: chunk_0 is gate-full with no row"; expect_text "chunk_0"
ok "refused"
echo "PASS: gate-full-without-row"
