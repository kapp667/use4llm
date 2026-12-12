#!/usr/bin/env bash
# Step A: find a sandbox configuration under which a test that reads an undeclared source file through its
# absolute path fails, while the real steps check still passes. Run from the repository root.
# Part 1 runs each variant from its own rc file (--noworkspace_rc), so the variants differ only in the lines
# shown. Part 2 runs the three checks under the workspace .bazelrc, which holds the chosen variant.
. "$(dirname "$0")/common.sh"
log=$(mktemp)
rcdir=$(mktemp -d)
ABS="$PWD/.claude/skills/verify-tla-plugin/scripts/use-home.sh"
clean() { sed -E "s|$OUT_ROOT/[0-9a-f]{32}|<out-root>/<output-base-hash>|g; s|$OUT_ROOT|<out-root>|g; s|$PWD|<repo>|g; s|$rcdir|<tmp>|g" | cut -c1-260; }
# bzrc <rc file or "workspace"> <command> <args>: Bazel with one rc file only, or with the workspace .bazelrc.
bzrc() {
	local rc=$1 cmd=$2; shift 2
	local start=()
	[ "$rc" = workspace ] || start=(--noworkspace_rc --bazelrc="$rc")
	"$BAZEL" --output_user_root="$OUT_ROOT" "${start[@]}" "$cmd" --repository_cache="$REPO_CACHE" "$@"
}
tlog() { grep -vE '^exec |^-+$' "$OUT_ROOT"/*/execroot/_main/bazel-out/k8-fastbuild/testlogs/prototypes/p13-bazel/experiments/"$1"/test.log | clean; }
# run <rc> <target> <args>: one test run, its digest and its test.log.
run() {
	local rc=$1 t=$2; shift 2
	bzrc "$rc" test "//prototypes/p13-bazel/experiments:$t" --nocache_test_results "$@" >"$log" 2>&1
	echo "exit $?"; digest "$log" | clean
	grep -hE 'generate-xml|linux-sandbox-pid1|cannot be below' "$log" | clean | head -2
	echo "test.log:"; tlog "$t"
}
# The rc files of the variants. base is the workspace .bazelrc before step A: its first six lines.
head -6 .bazelrc >"$rcdir/base"
MOUNTS="build --sandbox_add_mount_pair=/usr --sandbox_add_mount_pair=/bin --sandbox_add_mount_pair=/lib
build --sandbox_add_mount_pair=/lib64 --sandbox_add_mount_pair=/etc"
{ cat "$rcdir/base"; echo "build --sandbox_tmpfs_path=$PWD"; } >"$rcdir/v1-tmpfs-repo"
{ cat "$rcdir/base"; echo "build --sandbox_tmpfs_path=$PWD/.claude"; } >"$rcdir/v1-tmpfs-claude"
{ cat "$rcdir/base"; echo "build --sandbox_block_path=$PWD"; } >"$rcdir/v2-block-repo"
{ cat "$rcdir/base"; echo "build --experimental_use_hermetic_linux_sandbox"; } >"$rcdir/v3-hermetic-bare"
{ cat "$rcdir/v3-hermetic-bare"; echo "$MOUNTS"; } >"$rcdir/v4-hermetic-no-proc"
A=(--test_env=ABS_FILE="$ABS")

step "0. the workspace .bazelrc (the chosen variant, V5)"
clean <.bazelrc
step "V0. linux-sandbox as before step A: abs_read_test"
run "$rcdir/base" abs_read_test "${A[@]}"
step "V1. tmpfs over the whole source tree (--sandbox_tmpfs_path=<repo>): abs_read_test"
run "$rcdir/v1-tmpfs-repo" abs_read_test "${A[@]}"
step "V1'. tmpfs over <repo>/.claude only: abs_read_test, then the steps check with every input declared"
run "$rcdir/v1-tmpfs-claude" abs_read_test "${A[@]}"
bzrc "$rcdir/v1-tmpfs-claude" test //.claude/skills/verify-tla-plugin-steps:steps_test --nocache_test_results --test_output=all >"$log" 2>&1
echo "exit $?"; digest "$log" | clean; echo "test.log:"
grep -vE '^exec |^-+$' "$OUT_ROOT"/*/execroot/_main/bazel-out/k8-fastbuild/testlogs/.claude/skills/verify-tla-plugin-steps/steps_test/test.log | clean
step "V2. the source tree blocked (--sandbox_block_path=<repo>): abs_read_test"
run "$rcdir/v2-block-repo" abs_read_test "${A[@]}"
step "V3. hermetic sandbox, no mount pair: java_probe_test"
run "$rcdir/v3-hermetic-bare" java_probe_test
step "V4. hermetic sandbox, system folders mounted but not /proc: java_probe_test, then abs_read_test"
run "$rcdir/v4-hermetic-no-proc" java_probe_test
run "$rcdir/v4-hermetic-no-proc" abs_read_test "${A[@]}"
step "V5. hermetic sandbox, system folders and /proc mounted, Javac and Turbine out of workers (the workspace .bazelrc): java_probe_test"
run workspace java_probe_test

step "Check 0. a clean build of every target this prototype tests, under V5: which strategy runs each action"
"$BAZEL" --output_user_root="$OUT_ROOT" clean >/dev/null 2>&1
bzrc workspace build //.claude/skills/verify-tla-plugin-steps:steps_test //prototypes/p13-bazel/experiments:all \
	//plugins/TlaPlugin:all >"$log" 2>&1
echo "exit $?"; digest "$log" | clean

step "Check 1. abs_read_test under V5: an undeclared source file read by its absolute path"
run workspace abs_read_test "${A[@]}"
JAR=$(ls "$OUT_ROOT"/*/execroot/_main/bazel-out/k8-fastbuild/bin/plugins/TlaPlugin/TlaPlugin_deploy.jar)
step "Check 1'. abs_read_test under V5: an undeclared output of another target, read by its absolute path"
run workspace abs_read_test --test_env=ABS_FILE="$JAR"
step "Check 2a. the steps check without use-home.sh declared, under V5"
bzrc workspace test //prototypes/p13-bazel/experiments:steps_undeclared_test --nocache_test_results --test_output=all >"$log" 2>&1
echo "exit $?"; digest "$log" | clean; grep -E 'FileNotFound' "$log" | clean | head -2
step "Check 2b and 3. the steps check with use-home.sh declared, under V5 (20 bodies)"
bzrc workspace test //.claude/skills/verify-tla-plugin-steps:steps_test --nocache_test_results --test_output=all >"$log" 2>&1
echo "exit $?"; digest "$log" | clean; grep -E '^(PASS|FAIL|scope)' "$log"
step "Cost. the same steps check under V0, the configuration before step A"
bzrc "$rcdir/base" test //.claude/skills/verify-tla-plugin-steps:steps_test --nocache_test_results --test_output=all >"$log" 2>&1
echo "exit $?"; digest "$log" | clean; grep -E '^(PASS|FAIL|scope)' "$log"
rm -rf "$log" "$rcdir"
