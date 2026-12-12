# shellcheck shell=bash
# Shared by the journeys of the steps chunks and of the prototype CI (steps-*.sh and ci-*.sh). Source
# it; do not run it. It adds to lib-u4.sh, which sources lib-u3.sh, lib-u2.sh and lib.sh. Each journey
# plants one fault in the clone, runs the command a user would run, asserts the exit status and the
# failure text, then shows that the clean tree passes.
# The claims of these journeys are about the PATH of the CI container: no java, no python3, no
# compiler. `bzc` runs `bazel test` with $CUT as the PATH of every action and every test. Bazelisk is
# a node script, so `bz` and `bzc` run the Bazel 8.4.2 binary that bazelisk downloads. `buildgen
# check` starts a second Bazel and finds it by the name `bazel` on its PATH, so `bz` puts a link
# named `bazel` after $CUT.
. "$(dirname "${BASH_SOURCE[0]}")/lib-u4.sh"
HERE_U5=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
"$BZK" version >/dev/null 2>&1  # makes bazelisk download Bazel 8.4.2 when it is not in its cache
BZK_REAL=$(find "$BAZELISK_HOME/downloads" -type f -path '*/bin/bazel' 2>/dev/null | while read -r b; do
  "$b" --version 2>/dev/null | grep -q 'bazel 8\.4\.2' && { echo "$b"; break; }
done)
[ -n "$BZK_REAL" ] || { echo "REFUSE: bazelisk did not download Bazel 8.4.2 under $BAZELISK_HOME" >&2; exit 2; }
mkdir -p "$WORK/bazelbin"; ln -sf "$BZK_REAL" "$WORK/bazelbin/bazel"
bz() { (cd "$TREE" && env PATH="$CUT:$WORK/bazelbin" "$BZK_REAL" --output_user_root="$ROOT/bazel" "$@"); }
# bzc <command> <args>: a bazel command whose actions and tests run with $CUT as their PATH
bzc() { (cd "$TREE" && env PATH="/usr/local/bin:/usr/bin:/bin:$(dirname "$BZK_REAL")" "$BZK_REAL" --output_user_root="$ROOT/bazel" "$1" \
  --action_env=PATH="$CUT" --test_env=PATH="$CUT" --sandbox_add_mount_pair="$(dirname "$CUT")" "${@:2}"); }
# ctest_ok <target>: the target passes under the CI PATH
ctest_ok() { run bzc test --config=ci --test_output=errors "$@"; expect_rc 0 "control: clean tree passes $*"; ok "control: clean tree passes $*"; }
# ctest_fails <target> <regex>...: bazel test exits 3 (a test failed) and the log holds every regex
ctest_fails() {
  local t=$1; shift
  run bzc test --config=ci --test_output=all "$t"; [ "$RC" -eq 3 ] || die "test $t: expected exit 3, got $RC"
  for r in "$@"; do expect_text "$r"; done
}
# plant_fn <name>: runs one plant of u5-plants.py in the clone; the plant exits non-zero when the text it edits is absent
plant_fn() {
  (cd "$TREE" && python3 -I "$HERE_U5/u5-plants.py" "$1") || die "the plant $1 found nothing to edit: the file layout differs from this script's"
  changed; commit_fault
}
export CHUNK0=//prototypes/use-to-tla/ci:chunk_0
export COVERAGE=//prototypes/use-to-tla/ci:chunk_coverage_test
export CI_TEST=//prototypes/use-to-tla:tla_ci_test
