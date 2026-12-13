#!/usr/bin/env bash
# Journey: features/error-prone.md#moved-to-ep-off
# Claim: A15: a module moved to errorprone=false in expected.json fails gate_test
# Usage: CHECKOUT=<committed checkout> ep-gate-test-moved-off.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
run bzt test --config=ci //plugins/TlaPlugin:gate_test; expect_rc 0 "control: gate_test passes"
python3 - "$TREE/build/generated/expected.json" <<'PY'
import json, sys
p = sys.argv[1]
d = json.load(open(p))
d["modules"]["plugins/TlaPlugin"]["errorprone"] = False
open(p, "w").write(json.dumps(d, indent=2, sort_keys=True) + "\n")
PY
changed; commit_fault
run bzt test --config=ci --test_output=all //plugins/TlaPlugin:gate_test; [ "$RC" -ne 0 ] || die "gate_test passed with TlaPlugin moved to errorprone=false"
expect_text 'errorprone'
ok "gate_test refuses the moved module"
restore
run bzt test --config=ci //plugins/TlaPlugin:gate_test; expect_rc 0 "restored"
echo "PASS: ep-gate-test-moved-off"
