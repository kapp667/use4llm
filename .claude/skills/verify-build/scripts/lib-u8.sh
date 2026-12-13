# shellcheck shell=bash
# Shared by the journey of the tla2tools.jar release URL (buildgen-archived-url). Source it; do not run it. It adds to
# lib-u7.sh, which sources lib-u6.sh, lib-u5.sh, lib-u4.sh, lib-u3.sh, lib-u2.sh and lib.sh. The journey plants one
# fault in the clone, runs the check the user would run, asserts the exit status and the failure text, and first
# shows that the clean tree passes (the control).
. "$(dirname "${BASH_SOURCE[0]}")/lib-u7.sh"
HERE_U8=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
# plant8 <name>: one plant of u8-plants.py, run in the clone and committed. The plant exits non-zero when the text it
# edits is absent.
plant8() {
  (cd "$TREE" && python3 -I "$HERE_U8/u8-plants.py" "$@") || die "the plant $1 found nothing to edit: the file layout differs from this script's"
  changed; commit_fault
}
