#!/usr/bin/env bash
# Journey: features/error-prone.md#test-sources-clean
# Claim: K6: the test_lib Javac action carries neither the plugin nor -Werror, and TlaPlugin's does
# Usage: CHECKOUT=<committed checkout> ep-test-sources-clean.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u2.sh"
setup
aq() { (cd "$TREE" && env PATH="$CUT" "$BZK" --output_user_root="$ROOT/bazel" aquery --config=ci --include_param_files "mnemonic(Javac, $1)" 2>&1); }
OUT=$(aq //plugins/TlaPlugin:TlaPlugin); printf '%s' "$OUT" | grep -q 'Xplugin:ErrorProne' || die "control: the TlaPlugin action has no plugin argument"
OUT=$(aq //plugins/TlaPlugin:test_lib); printf '%s' "$OUT" | grep -q 'Javac' || die "no Javac action for test_lib: zero cases is a failure"
printf '%s' "$OUT" | grep -Eq 'Xplugin:ErrorProne|-Werror' && die "test_lib is compiled with Error Prone or -Werror"
ok "test sources are compiled without Error Prone and lint"
echo "PASS: ep-test-sources-clean"
