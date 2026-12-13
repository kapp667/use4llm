# shellcheck shell=bash
# Shared by the journeys of the CI checks that U6 moved into the build (ci-*.sh, shape-*.sh, gate-full-without-row,
# faults-*.sh, rerun-*.sh and writes-*.sh). Source it; do not run it. It adds to lib-u5.sh, which sources lib-u4.sh,
# lib-u3.sh, lib-u2.sh and lib.sh. Each journey plants one fault in the clone, runs the check the user would run,
# asserts the exit status and the failure text, then shows that the clean tree passes first (the control).
# The cut-PATH folder lives under the run's work folder. The sandbox hides that folder unless a mount pair names it, so
# the last line of this file puts the pair in the private .bazelrc for every Bazel run of a journey, as `bzc` does.
. "$(dirname "${BASH_SOURCE[0]}")/lib-u5.sh"
HERE_U6=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
# plant6 <name> [args]: one plant of u6-plants.py, run in the clone and committed. The plant exits non-zero when
# the text it edits is absent.
plant6() {
  (cd "$TREE" && python3 -I "$HERE_U6/u6-plants.py" "$@") || die "the plant $1 found nothing to edit: the file layout differs from this script's"
  changed; commit_fault
}
# shape_ok and shape_fails <regex>...: the workflow shape test, as `bazel test` runs it under the CI PATH
SHAPE=//ci:workflow_shape_test
shape_ok() { ctest_ok $SHAPE; }
shape_fails() { ctest_fails $SHAPE "$@"; }
# gate_levels_run: dump the tests of the tree, then run the gate-level binary on the dump. The binary cannot query
# the tree itself, so the dump is a query outside the sandbox, as the workflow runs it.
gate_levels_run() {
  run bash -c "cd '$TREE' && env PATH='$CUT:$WORK/bazelbin' '$BZK_REAL' --output_user_root='$ROOT/bazel' query --config=ci 'tests(//...)' --output=streamed_jsonproto > '$WORK/tests.json'"
  [ "$RC" -eq 0 ] || die "the query of the tests failed: $OUT"
  run bz run --config=ci //ci:gate_levels -- "$WORK/tests.json"
}
# A planted check may write outside the clone, and the fault of writes-hygiene-touch does.
trap 'rm -f /tmp/u6-fault; stop_server; rm -rf "$WORK"' EXIT
# Every Bazel run of these journeys, `bz run` of a check included, needs the mount pair of the cut PATH.
printf 'build --sandbox_add_mount_pair=%s\n' "$(dirname "$CUT")" >> "$WORK/home/.bazelrc"
