#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/faults.md#reproducible
# Claim: B19: a build time written into one zip entry makes ci/reproducible.sh exit 1 naming use-7.5.0-use-bin.zip
# Usage: CHECKOUT=<committed checkout> faults-reproducible-timestamp.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u6.sh"
setup

repro6() { run bash -c "cd \"$TREE\" && env PATH=\"$CUT:/usr/bin:/bin:$WORK/bazelbin\" bash ci/reproducible.sh"; }
repro6; expect_rc 0 "control: two cold builds give one zip"; ok "control"
mkdir -p "$TREE/use-assembly/stamp"
printf "%s\n" "def _impl(ctx):" "    out = ctx.actions.declare_file(\"buildtime.txt\")" "    ctx.actions.run_shell(outputs = [out], command = \"/bin/date +%s%N > \" + out.path, execution_requirements = {\"no-cache\": \"1\", \"no-remote\": \"1\"})" "    return [DefaultInfo(files = depset([out]))]" "buildtime = rule(implementation = _impl)" > "$TREE/use-assembly/stamp/stamp.bzl"
printf "%s\n" "load(\":stamp.bzl\", \"buildtime\")" "buildtime(name = \"buildtime\", visibility = [\"//visibility:public\"])" > "$TREE/use-assembly/stamp/BUILD.bazel"
plant "p=\"build/model.toml\"; s=open(p).read()
n=s.replace(\"layout = [\", \"layout = [{ \\\"from\\\" = \\\"//use-assembly/stamp:buildtime\\\", \\\"to\\\" = \\\"buildtime.txt\\\" }, \", 1)
assert n!=s; open(p,\"w\").write(n)"
run bz run --config=ci //tools/buildgen; expect_rc 0 "regenerate"; commit_fault
repro6; expect_rc 1 "fault: the two zips differ"; expect_text "use-7\.5\.0-use-bin\.zip"
ok "refused"
echo "PASS: faults-reproducible-timestamp"
