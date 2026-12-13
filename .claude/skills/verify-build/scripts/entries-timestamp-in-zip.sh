#!/usr/bin/env bash
# Journey: .claude/skills/verify-build/features/jar-entries.md#reproducible-zip
# Claim: B5: a build time written into one zip entry makes reproducible.sh exit 1 naming use-7.5.0-use-bin.zip
# Usage: CHECKOUT=<committed checkout> entries-timestamp-in-zip.sh   (exit 0: the fault is refused as stated)
HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
. "$HERE/lib-u4.sh"
setup

repro; expect_rc 0 "control: two cold builds give one zip"; expect_text 'PASS: 1 artifacts identical'
mkdir -p "$TREE/use-assembly/stamp"
printf '%s\n' 'def _impl(ctx):' '    out = ctx.actions.declare_file("buildtime.txt")' '    ctx.actions.run_shell(outputs = [out], command = "/bin/date +%s%N > " + out.path, execution_requirements = {"no-cache": "1", "no-remote": "1"})' '    return [DefaultInfo(files = depset([out]))]' 'buildtime = rule(implementation = _impl)' > "$TREE/use-assembly/stamp/stamp.bzl"
printf '%s\n' 'load(":stamp.bzl", "buildtime")' 'buildtime(name = "buildtime", visibility = ["//visibility:public"])' > "$TREE/use-assembly/stamp/BUILD.bazel"
# reproducible.sh builds the git archive of HEAD, so the regenerated files are committed with the plant
(cd "$TREE" && python3 -I -c 'p="build/model.toml"; s=open(p).read()
n=s.replace("layout = [", "layout = [{ \"from\" = \"//use-assembly/stamp:buildtime\", \"to\" = \"buildtime.txt\" }, ", 1)
assert n!=s; open(p,"w").write(n)') || die "the plant found nothing to edit: the file layout differs from this script's"
regen
changed; commit_fault
repro; expect_rc 1 "fault: the two zips differ"
expect_text 'FAIL: the two builds differ'; expect_text 'use-7\.5\.0-use-bin\.zip'
ok "refused"
echo "PASS: entries-timestamp-in-zip"
