#!/usr/bin/env python3
"""Build actions.tsv from the raw runs (strace + xtrace) and the target table below.

Usage: actions.py WORKTREE RAW_DIR CI_STEPS_TSV OUT_TSV
reads/writes: repository-relative files the run opened (strace openat), read-only vs O_WRONLY/O_RDWR/
O_CREAT, .git internals folded to `.git/*`. hidden_deps: environment variables the xtrace shows
expanded from the caller (GITHUB_*, HOOK, MV_CACHE...), temp folders, and network commands (execve).
"""
import os, re, sys, tempfile
TMP = os.path.join(tempfile.gettempdir(), "")

wt, raw, ci_steps, out = sys.argv[1:5]
wt = os.path.realpath(wt)
# action -> (script, CI step name, target, target_detail)
T = {
 "test-select-checks": ("ci/test-select-checks.sh", "Test the selector", "shell", "tests the selector that picks -pl; runs before Maven decides what to build"),
 "select-checks": ("ci/select-checks.sh", "Select the checks", "shell", "git diff to module list for -pl -am -amd; Maven has no changed-file selection (to prototype: gitflow-incremental-builder as a core extension)"),
 "hygiene": ("ci/hygiene.sh", "Check commit and file hygiene", "shell", "judges commit messages and a git range, not build output; a validate-phase exec would need the range as a property and a root POM change"),
 "check-role-split": ("ci/check-role-split.sh", "Check the role split of each commit", "shell", "judges each commit's file set over a git range"),
 "tla-base-check": ("ci/tla-base-check.sh", "Check that TLA+ has develop and that units start from TLA+", "shell", "judges branch ancestry; depends on the event's before-sha"),
 "pstack-extends": ("ci/pstack-extends.py", "Check the pstack files use-mode extends", "shell", "checks agent-skill text, no Java artifact"),
 "test-pstack-extends": ("ci/test-pstack-extends.sh", "Check the pstack files use-mode extends", "shell", "test of a CI script"),
 "test-upstream-intake": ("ci/test-upstream-intake.sh", "Test the upstream intake and the role split", "shell", "test of a CI script, builds temp git repos"),
 "test-check-role-split": ("ci/test-check-role-split.sh", "Test the upstream intake and the role split", "shell", "test of a CI script"),
 "test-ask-only-allowed": (".claude/hooks/test-ask-only-allowed.sh", "Test the hooks", "shell", "test of an agent hook"),
 "test-privacy-gate": (".claude/hooks/test-privacy-gate.sh", "Test the hooks", "shell", "test of an agent hook"),
 "test-pstack-acts": (".claude/hooks/test-pstack-acts.sh", "Test the hooks", "shell", "test of an agent hook; also ci.yml mode-checks"),
 "test-tla-pr-target": (".claude/hooks/test-tla-pr-target.sh", "Test the hooks", "shell", "test of an agent hook"),
 "verification-sync": ("ci/verification-sync.sh", "Check the verification skills are in sync", "shell", "up-to-date check against git history (sync commit vs covered files); Maven has none"),
 "plugin-skill-sync": ("ci/plugin-skill-sync.sh", "Check the verification skills are in sync", "shell", "up-to-date check against git history; tla.yml plugin-checks runs it too"),
 "p2p-selftest": (".claude/skills/verify-prototype-to-production/scripts/selftest.sh", "Check the plugin run records", "shell", "self-test of the record checker on fixtures"),
 "p2p-check-run": (".claude/skills/verify-prototype-to-production/scripts/check-run.py", "Check the plugin run records", "phase", "candidate: exec-maven-plugin at validate in plugins/TlaPlugin/checks (TLA+ zone POM, not upstream); to prototype: bind it and compare its verdict with the light job's"),
 "upstream-intake-list": ("ci/upstream-intake.sh", None, "shell", "scheduled; fetches github.com/useocl/use and opens an issue"),
 "upstream-watch": ("ci/upstream-watch.sh", None, "shell", "scheduled; GitHub search API"),
 "full-report": ("inline full.yml#report", None, "shell", "gh api issue on failure of other jobs; workflow-level, not build"),
 "release-verify": ("inline release.yml", None, "module", "already `mvn verify` of the root reactor"),
 "metrics-collection": ("inline metrics-collection.yml", None, "shell", "greps a build log artifact of another workflow and commits CSVs"),
}
ci = {}
for l in open(ci_steps):
    job, step, concl, sec = l.rstrip("\n").split("\t")
    if concl == "success":
        ci.setdefault(step, []).append(int(sec))

OPEN = re.compile(r'openat\([^,]+, "([^"]+)", ([A-Z_|]+)')
EXE = re.compile(r'execve\("([^"]+)"')
cols = "zone script action command reads writes seconds timing_source hidden_deps target target_detail upstream_pom jvm_startup_s evidence".split()
with open(out, "w") as f:
    f.write("\t".join(cols) + "\n")
    for a, (script, step, tgt, det) in T.items():
        d = os.path.join(raw, a)
        reads, writes, exes, envs = set(), set(), set(), set()
        cmd, secs, src, ev = script, "", "", ""
        if os.path.isdir(d) and os.path.exists(os.path.join(d, "exit")):
            cmd = open(os.path.join(d, "cmd")).read().strip()
            for line in open(os.path.join(d, "strace"), errors="replace"):
                m = OPEN.search(line)
                if m and "= -1" not in line:
                    p = m.group(1)
                    if p.startswith(wt + "/"):
                        p = p[len(wt) + 1:]
                    elif p.startswith(TMP) or p.startswith("/var/tmp"):
                        p = "$TMP"
                    else:
                        continue
                    p = ".git/*" if ".git" in p.split("/")[0] or "/.git/" in p else p
                    (writes if re.search(r"O_WRONLY|O_RDWR|O_CREAT", m.group(2)) else reads).add(p)
                m = EXE.search(line)
                if m:
                    exes.add(os.path.basename(m.group(1)))
            xt = open(os.path.join(d, "xtrace"), errors="replace").read()
            envs = set(re.findall(r'\b(GITHUB_\w+|GH_TOKEN|HOOK|RUNNER_TEMP|BASE_REF|MV_CACHE|PSTACK\w*|HOME)\b', open(os.path.join(wt, script)).read() if os.path.exists(os.path.join(wt, script)) else ""))
            rc = open(os.path.join(d, "exit")).read().strip()
            secs = open(os.path.join(d, "seconds")).read().strip()
            src = f"local strace run (exit {rc}); strace inflates time"
            ev = f"measured: raw/{a}/{{strace,xtrace,stdout}}"
            if step and step in ci:
                secs += f" (CI step {'/'.join(map(str, ci[step]))})"
                src += "; CI: runs 48548153004 48555149326 step durations"
        elif step and step in ci:
            secs, src, ev = "/".join(map(str, ci[step])), "CI job log step durations", "measured: ci-steps.tsv"
        else:
            src, ev = "not run", "not run: writes to GitHub (issue, commit) or needs a workflow_run artifact; read: workflow file"
        net = sorted(exes & {"gh", "curl", "git-remote-https"})
        hidden = ";".join(filter(None, [
            ("env:" + ",".join(sorted(envs))) if envs else "",
            ("network:" + ",".join(net)) if net else "",
            "tmp" if "$TMP" in writes else "",
            ".git state" if ".git/*" in writes else "",
            "cwd=repo root" if a not in ("full-report", "release-verify", "metrics-collection") else "",
        ]))
        lim = lambda s: ",".join(sorted(s)[:12]) + (f",+{len(s)-12}" if len(s) > 12 else "")
        up = "no" if tgt == "shell" else ("no (plugins/TlaPlugin/checks/pom.xml)" if tgt == "phase" else "root pom.xml already")
        jvm = "0 (no JVM)" if tgt == "shell" else "to prototype: mvn -o validate -pl plugins/TlaPlugin/checks wall time"
        f.write("\t".join(["cross", script, a, cmd, lim(reads), lim(writes), secs, src, hidden, tgt, det, up, jvm, ev]).replace("\n", " ") + "\n")
