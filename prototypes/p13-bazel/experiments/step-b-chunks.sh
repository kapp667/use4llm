#!/usr/bin/env bash
# Step B: one USE action and one TLC action per chunk, so that Bazel's cache alone decides which chunks go to TLC.
# Four cases on 4 chunks (80 bodies). Run from the repository root.
#   BAZEL     the Bazel or Bazelisk binary (default: bazel)
#   OUT       the folder for the output root, the repository cache and the disk cache (default: $PWD/../p13-chunks-out)
set -uo pipefail
BAZEL=${BAZEL:-bazel}
OUT=${OUT:-$PWD/../p13-chunks-out}
P=//.claude/skills/verify-tla-plugin-steps
CHUNKED=$P:steps_chunks_test
emitter=plugins/TlaPlugin/src/main/java/org/tzi/use/tla/core/Emitter.java
runner=plugins/TlaPlugin/src/main/java/org/tzi/use/tla/tlc/TlcRunner.java
log=$(mktemp) exec_log=$(mktemp)
bz() {
	"$BAZEL" --output_user_root="$OUT/root" "$@" --repository_cache="$OUT/repos" --disk_cache="$OUT/disk"
}
step() { echo; echo "=== $*"; }
# Runs the chunked test and prints: exit status, wall time, Bazel's process summary, the test verdict,
# and, from the execution log, every spawn of a chunk action with whether it ran or came from the cache.
run() {
	local t0 t1
	t0=$(date +%s.%N)
	bz test "$CHUNKED" --test_output=all --test_summary=short --execution_log_json_file="$exec_log" "$@" >"$log" 2>&1
	local rc=$?
	t1=$(date +%s.%N)
	echo "exit $rc, wall $(python3 -c "print(f'{$t1 - $t0:.1f}')") s"
	grep -E '^INFO: [0-9]+ process|^INFO: Elapsed|PASSED|FAILED|cached\)|^Executed' "$log"
	grep -E '^(PASS|FAIL)|^scope:|^  [0-9]+ x ' "$log" | head -5
	python3 -I - "$exec_log" <<'PY'
import json, sys
text, pos, dec, rows = open(sys.argv[1]).read(), 0, json.JSONDecoder(), []
while pos < len(text):
    while pos < len(text) and text[pos].isspace():
        pos += 1
    if pos >= len(text):
        break
    obj, pos = dec.raw_decode(text, pos)
    label = obj.get("targetLabel", "")
    if ":use_k" in label or ":tlc_k" in label:
        rows.append((label.split(":")[-1], obj.get("runner", "")))
print("chunk spawns in the execution log, with their runner (an action-cache hit spawns nothing):", len(rows))
for name, how in sorted(rows):
    print(f"  {name}: {how}")
for stage in ("use", "tlc"):
    hit = sum(1 for n, h in rows if n.startswith(stage) and h == "disk cache hit")
    ran = sum(1 for n, h in rows if n.startswith(stage)) - hit
    print(f"  {stage} actions: {ran} ran, {hit} from the disk cache, {4 - ran - hit} action-cache hits")
PY
}
step "0 version"
"$BAZEL" --version
rm -rf "$OUT/root" "$OUT/disk"
step "1 cold run of the chunked test: empty output root, empty disk cache"
run
step "1r the reference: the whole-test script bazel_test.sh on the same 80 bodies, on the jars Bazel built"
echo "(the steps_test rule sets env STEPS_LIMIT=20, and --test_env does not override a rule's env attribute, so the"
echo " script runs here outside Bazel's test runner, with the same arguments)"
exec_root=$(bz info execution_root 2>/dev/null)
files() { bz cquery --output=files "$@" 2>/dev/null | sed "s|^|$exec_root/|"; }
tmp=$(mktemp -d)
t0=$(date +%s.%N)
TEST_TMPDIR=$tmp STEPS_LIMIT=80 bash .claude/skills/verify-tla-plugin-steps/bazel_test.sh \
	$(files //use-gui:use_gui_deploy.jar) $(files //plugins/TlaPlugin:TlaPlugin_deploy.jar) $(files @tla2tools//jar:file) \
	$(files //use-core:home_files) >"$log" 2>&1
echo "exit $?, wall $(python3 -c "print(f'{$(date +%s.%N) - $t0:.1f}')") s"
grep -E '^(PASS|FAIL)|^scope:' "$log"
rm -rf "$tmp"
step "1b warm no-op"
run
step "2 a plugin change that leaves every generated spec identical: a new constant in TlcRunner"
sed -i 's/^public final class TlcRunner {/&\n\tpublic static final int P13_PROBE = 1;/' "$runner"
git diff --stat -- "$runner"
run
git checkout -- "$runner"
step "3 a plugin change that alters the generated spec: the unchanged fault of make-broken-jar.sh, applied to the source"
sed -i 's/if (!rest.isEmpty()) {/if (false) {/' "$emitter"
git diff --stat -- "$emitter"
run
git checkout -- "$emitter"
step "3b a fault that alters only the chunks with an if: the else fault of make-broken-jar.sh"
sed -i 's/String cond = truth(f.cond(), st);/String cond = "FALSE";/' "$emitter"
git diff --stat -- "$emitter"
run
git checkout -- "$emitter"
step "4 the fault removed: back to the committed sources"
git status --short -- plugins
run
step "5 the else fault and its removal again, without --disk_cache: the local action cache keeps one entry per output"
nodisk() { "$BAZEL" --output_user_root="$OUT/root" test "$CHUNKED" --repository_cache="$OUT/repos" --test_summary=short \
	--explain="$log.explain" >"$log" 2>&1; echo "exit $?"; grep -E '^INFO: [0-9]+ process|PASSED|FAILED|cached\)' "$log"
	echo "TLC actions executed, from --explain: $(grep -c 'TLC stage of chunk' "$log.explain")"; }
sed -i 's/String cond = truth(f.cond(), st);/String cond = "FALSE";/' "$emitter"
nodisk
git checkout -- "$emitter"
nodisk
bz shutdown
rm -f "$log" "$log.explain" "$exec_log"
