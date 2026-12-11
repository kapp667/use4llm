#!/usr/bin/env bash
# Journey: features/sandbox.md#spawn-strategy-removed
# Claim: With --spawn_strategy=linux-sandbox removed from .bazelrc, the build step of the ci job fails because its summary names a runner other than linux-sandbox (D7).
# Usage: CHECKOUT=<committed checkout> spawn-strategy-removed.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib.sh"
setup
STEP=$WORK/build-step.sh
CHECK=$WORK/runner-check-step.sh
python3 - "$TREE/.github/workflows/pr.yml" "$STEP" "$CHECK" <<'PY'
import re, sys
lines = open(sys.argv[1]).read().splitlines()

def block(run_line):
    """The shell text of the `run:` at run_line, whether inline or a block scalar."""
    indent = len(lines[run_line]) - len(lines[run_line].lstrip())
    body = lines[run_line].split("run:", 1)[1].strip()
    block_scalar = body in ("|", ">", "|-")
    out = [] if block_scalar else [body]
    for l in lines[run_line + 1:]:
        if l.strip() and len(l) - len(l.lstrip()) <= indent:
            break
        out.append(l[indent + 2:] if block_scalar else l.strip())
    return "\n".join(out) + "\n"

i = next(n for n, l in enumerate(lines) if "bazel build --config=ci //..." in l)
while not re.match(r"\s*(-\s*)?run:", lines[i]):
    i -= 1
open(sys.argv[2], "w").write(block(i))
# the step that reads the process summary of the logs: its `run:` follows its name
n = next(n for n, l in enumerate(lines) if "Check that every action ran in the Linux sandbox" in l)
while not re.match(r"\s*(-\s*)?run:", lines[n]):
    n += 1
open(sys.argv[3], "w").write(block(n))
PY
# the variables and the `bazel` command the workflow provides: Bazelisk installed as bazel, runner temp folder
mkdir -p "$WORK/runner-temp" "$WORK/shim"
# SHIM_DISK_CACHE names a cold disk cache for the phase: a warm one answers every action from the cache and hides the runner
printf '#!/usr/bin/env bash\nexec bazelisk --output_user_root="%s/bazel" "$@" --disk_cache="$SHIM_DISK_CACHE"\n' "$ROOT" > "$WORK/shim/bazel"
chmod +x "$WORK/shim/bazel"
export RUNNER_TEMP=$WORK/runner-temp GITHUB_WORKSPACE=$TREE CI=true PATH="$WORK/shim:$PATH"
[ -s "$STEP" ] && [ -s "$CHECK" ] || die "could not extract the build step and the runner check of pr.yml"
# the workflow's check reads build.log and test.log; the build log stands for both here
phase() {  # phase <name>: the build step, then the runner check on its log
  export SHIM_DISK_CACHE=$WORK/disk-cache-$1; rm -f "$RUNNER_TEMP"/*.log
  run bash -c 'cd "$0" && bash -euo pipefail "$1"' "$TREE" "$STEP"
  [ "$RC" -eq 0 ] || return 0
  cp "$RUNNER_TEMP/build.log" "$RUNNER_TEMP/test.log"
  run bash -c 'cd "$0" && bash -euo pipefail "$1"' "$TREE" "$CHECK"
}
phase clean; expect_rc 0 "clean tree: build step and runner check"; ok "the build step and the runner check pass on the clean tree"
grep -v -e '--spawn_strategy=linux-sandbox' "$TREE/.bazelrc" > "$WORK/bazelrc" && cp "$WORK/bazelrc" "$TREE/.bazelrc"
changed
commit_fault
bz clean >/dev/null 2>&1
phase fault
[ "$RC" -ne 0 ] || die "the build step and the runner check passed with the default spawn strategies"
expect_text '\bworker\b'
ok "the build step fails and names the worker runner"
restore
echo "PASS: spawn-strategy-removed"
