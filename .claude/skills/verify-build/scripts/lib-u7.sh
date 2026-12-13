# shellcheck shell=bash
# Shared by the journeys of the upstream POM sync (ci-import-pom-unmapped, ci-pom-dropped-by-git-rm,
# shape-upstream-maven and buildgen-table-bad-blob). Source it; do not run it. It adds to lib-u6.sh, which
# sources lib-u5.sh, lib-u4.sh, lib-u3.sh, lib-u2.sh and lib.sh. Each journey plants one fault in the clone,
# runs the check the user would run, asserts the exit status and the failure text, and first shows that the
# clean tree passes (the control).
. "$(dirname "${BASH_SOURCE[0]}")/lib-u6.sh"
HERE_U7=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
# plant7 <name> [args]: one plant of u7-plants.py, run in the clone and committed. The plant exits non-zero when
# the text it edits is absent.
plant7() {
  (cd "$TREE" && python3 -I "$HERE_U7/u7-plants.py" "$@") || die "the plant $1 found nothing to edit: the file layout differs from this script's"
  changed; commit_fault
}
# X is the upstream commit of useocl/use that the intake replays. It changes use-core/pom.xml and use-gui/pom.xml.
X=4561feb5a5318fe3aaf10ef55a685eb962d9bfdd
