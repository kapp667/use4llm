#!/usr/bin/env bash
# Journey: features/toolchains.md#system-python
# Claim: With bootstrap_impl=system_python the generator, run with no python3 on PATH, exits 127 (D8).
# Usage: CHECKOUT=<committed checkout> bootstrap-system-python.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib.sh"
setup
# a PATH with every tool of /usr/bin and /bin except python*, plus bazelisk
BIN=$WORK/bin; mkdir -p "$BIN"
for d in /bin /usr/bin; do
  for f in "$d"/*; do case "$(basename "$f")" in python*) ;; *) ln -sf "$f" "$BIN/$(basename "$f")" 2>/dev/null ;; esac; done
done
ln -sf "$(command -v bazelisk)" "$BIN/bazelisk"
# on a host where bazelisk is a Node script, its interpreter must be on the cut PATH too (it is not python)
if head -n 1 "$(command -v bazelisk)" | grep -q node; then ln -sf "$(command -v node)" "$BIN/node"; fi
NOPY="env PATH=$BIN USE_BAZEL_VERSION=8.4.2"
env PATH="$BIN" sh -c 'command -v python3' >/dev/null && die "python3 is still on the cut PATH"
run $NOPY bash -c 'cd "$0" && bazelisk --output_user_root="$1/bazel" run //tools/buildgen -- check' "$TREE" "$ROOT"
expect_rc 0 "clean tree, no python3 on PATH"; ok "check runs on the hermetic interpreter"
sed -i 's/bootstrap_impl=script/bootstrap_impl=system_python/' "$TREE/.bazelrc"
changed
commit_fault
run $NOPY bash -c 'cd "$0" && bazelisk --output_user_root="$1/bazel" run //tools/buildgen -- check' "$TREE" "$ROOT"
expect_rc 127 "system_python with no python3"
expect_text "python3': No such file or directory"
ok "system_python needs the host python3 and exits 127"
restore
echo "PASS: bootstrap-system-python"
