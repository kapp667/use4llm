"""Lot B of U5 (spec 3): the prototype CI under Bazel. The model keys, the hand-written package and its target, the file
name that no label accepts, the workflow, and the output pruning of `tla-ci.sh`, which runs here on a tree of stub steps
(the real steps need a USE home and TLC; the `tla_ci` targets run them). Same host step and same
helpers as u5_tree_test.
"""
import os
import re
import shutil
import subprocess
import tempfile
import unittest

from tools.buildgen.u4_tree_test import ROOT, exists, git, model, read

PROTO = "prototypes/use-to-tla"
TLA_CI = f"{PROTO}/ci/tla-ci.sh"
USE_RELEASE_URL_FRAGMENT = "use-7.5.0"
COMMIT = "151cc6c2b8a5515c49593cb34b294cd025f336dc"


def download(name):
    return next((d for d in model()["download"] if d["name"] == name), None)


class Downloads(unittest.TestCase):
    def test_the_use_release_is_an_extracted_archive_with_the_same_url_and_digest(self):
        d = download("use_bin_7_5_0")
        self.assertEqual(d["kind"], "archive")
        self.assertIn(USE_RELEASE_URL_FRAGMENT, d["url"])
        self.assertRegex(d["sha256"], r"^9b5a49d1[0-9a-f]{56}$")

    def test_the_translator_of_the_base_commit_is_a_pinned_archive_of_its_folder(self):
        d = download("translator_151cc6c")
        self.assertEqual(d["kind"], "archive")
        self.assertEqual(d["url"], f"https://github.com/kapp667/use4llm/archive/{COMMIT}.tar.gz")
        self.assertRegex(d["sha256"], r"^[0-9a-f]{64}$")
        self.assertEqual(d["strip_prefix"], f"use4llm-{COMMIT}")
        self.assertEqual(d["files"], [f"{PROTO}/translator/**"])

    def test_tla2tools_keeps_its_url_and_digest(self):
        d = download("tla2tools")
        self.assertEqual(d["kind"], "file")
        self.assertRegex(d["sha256"], r"^df7cef5d[0-9a-f]{56}$")

    def test_b14_no_uncovered_row_hides_the_prototype_folder(self):
        self.assertEqual([u for u in model().get("uncovered", []) if u["glob"].startswith(PROTO)], [])


class Package(unittest.TestCase):
    def test_b1_every_test_of_the_prototype_ci_is_in_the_pr_gate(self):
        for t in tla_ci_targets():
            self.assertIn("gate-pr", t["tags"], t["name"])

    def test_b15_no_file_of_the_prototype_folder_has_a_colon_in_its_name(self):
        # A label refuses `:` in a target name; the stray file `...wrreplay.cmd):s.index(if` broke `//prototypes/use-to-tla`.
        bad = [f for f in git("ls-files", "--", PROTO) if ":" in os.path.basename(f)]
        self.assertEqual(bad, [])

    def test_b15_the_stray_file_is_renamed_or_deleted_not_left_under_its_old_name(self):
        self.assertEqual([f for f in git("ls-files", "--", PROTO) if "s.index(if" in f], [])


class Workflow(unittest.TestCase):
    def test_b16_the_pr_workflow_has_no_prototype_job_and_the_ci_job_runs_the_pr_gate_u6_b4(self):
        text = read(".github/workflows/pr.yml")
        jobs = re.findall(r"^  ([A-Za-z0-9_-]+):\s*$", text.split("\njobs:\n")[1], re.M)
        self.assertNotIn("tla-prototype", jobs)
        self.assertRegex(text, r"bazel test .*--test_tag_filters=gate-pr,-host .*//\.\.\.", "B4: the PR gate filters gate-pr,-host")


STUB = """#!/bin/sh
# a step that succeeds: it writes into the folder it is given when that folder is under the out dir
case "${1:-}" in "$TLA_STUB_OUT"/*) mkdir -p "$1" && echo payload > "$1/payload.txt" ;; esac
[ -n "${TLA_STUB_FAIL:-}" ] && case "$0 $*" in *"$TLA_STUB_FAIL"*) echo "stub failure" >&2; exit 3 ;; esac
exit 0
"""


def stub_tree(tmp):
    """tla-ci.sh copied to a tree in which every script it names is a stub, and python3 is a stub too."""
    ci = os.path.join(tmp, PROTO, "ci")
    os.makedirs(ci)
    shutil.copy(os.path.join(ROOT, TLA_CI), os.path.join(ci, "tla-ci.sh"))
    text = "\n".join(l for l in read(TLA_CI).splitlines() if not l.startswith("an="))
    loop = re.search(r"for n in ([0-9 ]+); do", text)
    for m in re.finditer(r'"\$(here|an)/([^"]+)"', text):
        base = ci if m.group(1) == "here" else os.path.join(ci, "..", "analysis")
        names = [m.group(2).replace("$n", n) for n in loop.group(1).split()] if "$n" in m.group(2) else [m.group(2)]
        for name in names:
            path = os.path.normpath(os.path.join(base, name))
            if not os.path.isfile(path):
                os.makedirs(os.path.dirname(path), exist_ok=True)
                with open(path, "w") as f:
                    f.write(STUB)
                os.chmod(path, 0o755)
    bindir = os.path.join(tmp, "bin")
    os.makedirs(bindir)
    with open(os.path.join(bindir, "python3"), "w") as f:
        f.write(STUB)
    os.chmod(os.path.join(bindir, "python3"), 0o755)
    return os.path.join(ci, "tla-ci.sh"), bindir


def tla_ci_targets():
    """The attributes of each tla_ci_test target. The BUILD file is also valid Python, so it runs here on stub rules."""
    targets = []

    def refuse(message):
        raise ValueError(message)

    rules = {"load": lambda *a: None, "glob": lambda *a, **k: [], "filegroup": lambda **k: None, "fail": refuse,
             "tla_ci_test": lambda **k: targets.append(k)}
    exec(compile(read(f"{PROTO}/BUILD.bazel"), "BUILD.bazel", "exec"), rules)
    return targets


def run_ci(keep=False, fail="", only=(), skip=(), planted=""):
    tmp = os.path.realpath(tempfile.mkdtemp(prefix="tla-ci-", dir=os.environ.get("TEST_TMPDIR")))
    script, bindir = stub_tree(tmp)
    if planted:
        with open(script, encoding="utf-8") as f:
            text = f.read()
        with open(script, "w", encoding="utf-8") as f:
            f.write(text.replace("\nstep coverage ", f"\nstep {planted} true\nstep coverage ", 1))
    out = os.path.join(tmp, "out")
    env = {"PATH": f"{bindir}:/usr/bin:/bin", "HOME": tmp, "USE_FORK": tmp, "USE_RELEASE": tmp, "TLA2TOOLS": tmp,
           "TLA_STUB_OUT": out, "TLA_STUB_FAIL": fail,
           "TLA_CI_ONLY": " ".join(only), "TLA_CI_SKIP": " ".join(skip)}
    if keep:
        env["TLA_CI_KEEP"] = "1"
    p = subprocess.run(["bash", script, out], env=env, capture_output=True, text=True, timeout=120)
    payloads = sorted(os.path.relpath(os.path.join(d, f), out)
                      for d, _, fs in os.walk(out) for f in fs if f == "payload.txt")
    logs = sorted(f for f in os.listdir(out) if f.endswith(".log"))
    return p, payloads, logs


def passed(stdout):
    return re.findall(r"^PASS (\S+)", stdout, re.M)


class Split(unittest.TestCase):
    def runs(self, planted=""):
        """The targets that run each step, by the name of the step."""
        runs = {}
        for t in tla_ci_targets():
            p, _, _ = run_ci(only=t.get("only", ()), skip=t.get("skip", ()), planted=planted)
            self.assertEqual(p.returncode, 0, t["name"] + p.stdout + p.stderr)
            for step in passed(p.stdout):
                runs.setdefault(step, []).append(t["name"])
        return runs

    def test_each_step_of_the_script_runs_in_exactly_one_target(self):
        runs = self.runs()
        self.assertEqual(sorted(runs), sorted(passed(run_ci()[0].stdout)))
        self.assertEqual({s: t for s, t in runs.items() if len(t) != 1}, {})
        self.assertEqual(runs["probe_check"], runs["probe"], "probe_check reads the output of probe")

    def test_a_step_that_no_target_lists_runs_in_tla_ci_test(self):
        self.assertEqual(self.runs(planted="planted")["planted"], ["tla_ci_test"])


class Pruning(unittest.TestCase):
    def test_b10_a_passing_step_leaves_its_log_and_not_its_folder(self):
        p, payloads, logs = run_ci()
        self.assertEqual(p.returncode, 0, p.stdout + p.stderr)
        self.assertEqual(p.stdout.splitlines()[-1], "ALL TLA CHECKS PASS")
        self.assertEqual(len(re.findall(r"^PASS ", p.stdout, re.M)), 32)
        self.assertEqual(payloads, [])
        self.assertEqual(len(logs), 32)

    def test_b11_with_tla_ci_keep_every_step_folder_stays(self):
        p, payloads, logs = run_ci(keep=True)
        self.assertEqual(p.returncode, 0, p.stdout + p.stderr)
        self.assertGreater(len(payloads), 20)
        self.assertIn("s1/payload.txt", payloads)

    def test_a_failing_step_still_stops_the_run_with_a_fail_line_and_no_success_line(self):
        p, _, _ = run_ci(fail="run-s3.sh")
        self.assertNotEqual(p.returncode, 0)
        self.assertRegex(p.stdout, r"(?m)^FAIL s3 ")
        self.assertNotIn("ALL TLA CHECKS PASS", p.stdout)
        self.assertNotIn("PASS s4 ", p.stdout)


if __name__ == "__main__":
    unittest.main()
