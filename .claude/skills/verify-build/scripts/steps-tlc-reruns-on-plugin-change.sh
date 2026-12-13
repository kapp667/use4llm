#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/steps-chunks.md#rerun-after-plugin-change
# Claim: A11, A12: a plugin-only change reruns UseChunk and never TlcChunk; a TlcChunk action that lists the plugin jar fails with 'TlcChunk reran after a plugin-only change'
# Usage: CHECKOUT=<committed checkout> steps-tlc-reruns-on-plugin-change.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u5.sh"
setup

# The check a user runs after a change that moves the plugin jar and leaves the generated spec alone.
cat > "$WORK/rerun-check.sh" <<'SH'
#!/usr/bin/env bash
# usage: rerun-check.sh <tree> <bazelisk> <output user root> <CI path> <explain file>
cd "$1" || exit 2
"$2" --output_user_root="$3" test --config=ci --test_output=errors --action_env=PATH="$4" --test_env=PATH="$4" \
  --sandbox_add_mount_pair="$(dirname "$4")" --explain="$5" --verbose_explanations //prototypes/use-to-tla/ci:chunk_0 \
  || { echo "chunk_0 failed after a plugin-only change"; exit 1; }
grep -q UseChunk "$5" || { echo "UseChunk did not rerun after a plugin-only change"; exit 1; }
if grep -q TlcChunk "$5"; then echo "TlcChunk reran after a plugin-only change"; exit 1; fi
SH
rerun_check() { run env PATH="/usr/local/bin:/usr/bin:/bin:$(dirname "$BZK_REAL")" bash "$WORK/rerun-check.sh" "$TREE" "$BZK_REAL" "$ROOT/bazel" "$CUT" "$WORK/explain.txt"; }
ctest_ok $CHUNK0
plant_fn plugin_noop
rerun_check; expect_rc 0 "control: plugin-only change"; ok "control: no TlcChunk rerun"
restore
plant_fn tlc_action_lists_the_plugin
ctest_ok $CHUNK0
plant_fn plugin_noop
rerun_check; expect_rc 1 "planted TlcChunk input"; expect_text 'TlcChunk reran after a plugin-only change'
ok "refused"
echo "PASS: steps-tlc-reruns-on-plugin-change"
