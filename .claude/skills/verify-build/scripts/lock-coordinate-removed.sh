#!/usr/bin/env bash
# Journey: features/lock-integrity.md#coordinate-removed
# Claim: An artifact entry removed from a lock fails //build:lock_complete_test with MISSING (C12).
# Usage: CHECKOUT=<committed checkout> lock-coordinate-removed.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib.sh"
setup
run bz test --config=ci --test_output=all //build:lock_complete_test; expect_rc 0 "clean tree: lock_complete_test"; ok "clean lock passes"
LOCK=$(lock_of_first_set)
python3 - "$LOCK" <<'PY'
import json, sys
p = sys.argv[1]
d = json.load(open(p))
name = sorted(d["artifacts"])[0]
print("removing", name)
del d["artifacts"][name]
json.dump(d, open(p, "w"), indent=2)
PY
commit_fault
run bz test --config=ci --test_output=all //build:lock_complete_test
[ "$RC" -ne 0 ] || die "lock_complete_test passed with an artifact removed from the lock"
expect_text 'MISSING .*: absent from the lock'
ok "lock_complete_test names the missing coordinate"
restore
run bz test --config=ci //build:lock_complete_test; expect_rc 0 "after restoring"; ok "restored lock passes"
echo "PASS: lock-coordinate-removed"
