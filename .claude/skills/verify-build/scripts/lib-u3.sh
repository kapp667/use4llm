# shellcheck shell=bash
# Shared by the test journeys (tests-*.sh and skew-exclusion-removed.sh). Source it; do not run it.
# It adds to lib-u2.sh, which sources lib.sh. Each journey plants one fault in the clone, runs the
# command a user would run, asserts the exit status and the failure text, then restores and shows
# that the clean tree passes again.
# COURSIER_CACHE: where the Maven artifacts that the build resolves are cached. The default is the
# user's own cache, read before lib.sh swaps HOME for a private one.
export COURSIER_CACHE=${COURSIER_CACHE:-$HOME/.cache/coursier}
. "$(dirname "${BASH_SOURCE[0]}")/lib-u2.sh"
JU=use-core/src/test/java/org/tzi/use/planted
# bazel test with the test PATH; the target must pass
test_ok() { run bzt test --config=ci "$@"; expect_rc 0 "control: clean tree passes $*"; ok "control: clean tree passes $*"; }
# test_fails <target> <regex>...: bazel test exits 3 (a test failed) and the log holds every regex
test_fails() {
  local t=$1; shift
  run bzt test --config=ci --test_output=all "$t"; [ "$RC" -eq 3 ] || die "test $t: expected exit 3, got $RC"
  for r in "$@"; do expect_text "$r"; done
}
# regenerate the BUILD files from build/model.toml
regen() { run bz run --config=ci //tools/buildgen; expect_rc 0 "regenerate"; }
# plant_test_class <Name> <body>: a JUnit 5 test class in use-core, as the file a developer adds
plant_test_class() {
  mkdir -p "$TREE/$JU"
  printf 'package org.tzi.use.planted;\n\nimport org.junit.jupiter.api.Assumptions;\nimport org.junit.jupiter.api.Test;\n\npublic class %s {\n%s\n}\n' "$1" "$2" > "$TREE/$JU/$1.java"
}
