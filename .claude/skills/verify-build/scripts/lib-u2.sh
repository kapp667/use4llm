# shellcheck shell=bash
# Shared by the Error Prone, JPMS, jar-entries, Checkstyle, provided-scope and version-skew
# journeys. Source it; do not run it. It adds to lib.sh, which it sources.
# Each journey plants one fault in the clone, runs the command a user would run, asserts the exit
# status and the failure text, then restores and shows that the clean tree passes again.
# VERIFY_BUILD_CI_PATH: a folder that is the whole PATH of a build. It must hold the tools of a
# build action and no java, python3 or compiler, as the PATH of the CI container does. When unset,
# the library fills a folder under the run's work folder with links to the tools in CI_TOOLS.
. "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
CI_TOOLS="awk base64 basename bash bzip2 cat chmod cmp cp curl cut dash date dd diff dirname echo env
  false find getconf git grep gunzip gzip head hostname id install kill ln ls mawk md5sum mkdir mktemp
  mv node nproc perl printf ps pwd readlink realpath rm rmdir sed sh sha256sum sleep sort stat sync
  tail tar tee test touch tr true uname uniq unzip wc which xargs xz yes
  comm du expr fold join mkfifo nl od paste printenv seq sha1sum shuf split tac timeout truncate"
if [ -z "${VERIFY_BUILD_CI_PATH:-}" ]; then
  VERIFY_BUILD_CI_PATH=$WORK/ci-path
  mkdir -p "$VERIFY_BUILD_CI_PATH"
  for t in $CI_TOOLS; do
    p=$(command -v "$t") && ln -sf "$p" "$VERIFY_BUILD_CI_PATH/$t"
  done
fi
CUT=$VERIFY_BUILD_CI_PATH
BZK=$(command -v bazelisk) || { echo "REFUSE: bazelisk is not on PATH" >&2; exit 2; }
# builds run with the CI PATH: no java, no python3, no compiler
bz() { (cd "$TREE" && env PATH="$CUT" "$BZK" --output_user_root="$ROOT/bazel" "$@"); }
# tests need the standard tools of a test action; the hermetic toolchains are the same
bzt() { (cd "$TREE" && env PATH="/usr/local/bin:/usr/bin:/bin:$(dirname "$BZK")" "$BZK" --output_user_root="$ROOT/bazel" "$@"); }
TLA=plugins/TlaPlugin
JAVA_MAIN=$TLA/src/main/java/org/tzi/use/tla
build_ok() { run bz build --config=ci "$@"; expect_rc 0 "control: clean tree builds $*"; ok "control: clean tree builds $*"; }
build_fails() {  # build_fails <target> <regex>...: exit 1 and every regex in the output
  local t=$1; shift
  run bz build --config=ci "$t"; [ "$RC" -eq 1 ] || die "build $t: expected exit 1, got $RC"
  for r in "$@"; do expect_text "$r"; done
}
# dump the Javac actions with their param files and run the Error Prone aquery check on the dump
ep_aquery() {
  run bash -c "cd '$TREE' && env PATH='$CUT' '$BZK' --output_user_root='$ROOT/bazel' aquery --config=ci --include_param_files --output=jsonproto 'mnemonic(Javac, //...)' > '$WORK/dump.json'"
  expect_rc 0 "aquery dump"
  run bz run --config=ci //build:ep_aquery -- "$WORK/dump.json"
}
