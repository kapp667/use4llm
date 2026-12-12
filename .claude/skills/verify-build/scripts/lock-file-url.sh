#!/usr/bin/env bash
# Journey: features/lock-integrity.md#file-url
# Claim: A file:// repository URL in a lock fails //build:lock_complete_test (C12).
# Usage: CHECKOUT=<committed checkout> lock-file-url.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib.sh"
setup
LOCK=$(lock_of_first_set)
python3 - "$LOCK" <<'PY'
import json, sys
p = sys.argv[1]
d = json.load(open(p))
d["repositories"] = {("file:///tmp/m2" if k.startswith("https://") else k): v for k, v in d["repositories"].items()}
json.dump(d, open(p, "w"), indent=2)
PY
commit_fault
run bz test --config=ci --test_output=all //build:lock_complete_test
[ "$RC" -ne 0 ] || die "lock_complete_test passed with file:// repositories"
expect_text 'no https repository lists'
ok "lock_complete_test refuses the file:// URL"
restore
run bz test --config=ci //build:lock_complete_test; expect_rc 0 "after restoring"; ok "restored lock passes"
echo "PASS: lock-file-url"
