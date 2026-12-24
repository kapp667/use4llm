"""Claims of U8 (spec 3) that the committed tree itself answers: the tla2tools download, the inventory check
`archived-repo.sh` and its scope, the `run-all.sh` rows, the fault row and patch, and the inventory result.

`archived-repo.sh` runs on scratch folders and on the checkout, so each claim is what a user sees: the exit status and
the `<path>:<line>:` lines. The checkout comes from $U1_SOURCE_ROOT, as for u4_tree_test (the host sandbox hides the tree).
"""
import glob
import os
import re
import shutil
import subprocess
import tempfile
import tomllib
import unittest

from tools.buildgen.u4_tree_test import GIT_ENV, ROOT, read

NEW = "https://github.com/kapp667/use4llm/releases/download/tla2tools-2.0-2026-11-28/tla2tools.jar"
OLD = NEW.replace("kapp667/use4llm/", "kapp667/use4llm-plugins/")
SHA = "df7cef5d37bcca879817424c001696e07fd094d68a72690449af3045fd972469"
NAMED = "kapp667/use4llm-plugins"
CHECKS = "plugins/docs/bazel-migration/run/checks"
INPUTS = "plugins/docs/bazel-migration/run/evidence/inputs"
ARCHIVED_REPO = os.path.join(ROOT, CHECKS, "archived-repo.sh")
# R10: one file of each class of the scope, then three files outside it.
IN_SCOPE = [".github/workflows/pr.yml", "ci/BUILD.bazel", "use-assembly/BUILD.bazel", "build/model.toml",
            "build/rules/policy.bzl", ".bazelrc", "pom.xml", "MODULE.bazel.lock", ".bazelversion",
            "build/m2_x_install.json", "x/BUILD", "y/WORKSPACE"]
OUTSIDE = ["plugins/docs/x.md", ".claude/hooks/x.py", "prototypes/x.txt"]


def archived_repo(tree):
    p = subprocess.run(["bash", ARCHIVED_REPO, tree], capture_output=True, text=True, env=GIT_ENV)
    return p.returncode, p.stdout + p.stderr


def scratch(paths):
    tmp = tempfile.mkdtemp(prefix="archived-")
    for rel in paths:
        os.makedirs(os.path.dirname(os.path.join(tmp, rel)), exist_ok=True)
        with open(os.path.join(tmp, rel), "w") as f:
            f.write(f"first line\nuses {NAMED}\n")
    return tmp


class Download(unittest.TestCase):
    def test_r1_the_model_row_points_at_the_release_of_this_repository(self):
        rows = [r for r in tomllib.loads(read("build/model.toml"))["download"] if r["name"] == "tla2tools"]
        self.assertEqual([(r["url"], r["sha256"], r["kind"]) for r in rows], [(NEW, SHA, "file")])

    def test_r2_the_generated_module_fetches_the_same_file_with_the_same_digest(self):
        calls = re.findall(r'http_file\(\n    name = "tla2tools",\n(.*?)\n\)', read("MODULE.bazel"), re.S)
        self.assertEqual(len(calls), 1)
        self.assertIn(f'url = "{NEW}"', calls[0])
        self.assertIn(f'sha256 = "{SHA}"', calls[0])
        self.assertEqual([x for x in read("MODULE.bazel").splitlines() if "tla2tools.jar" in x], [f'    url = "{NEW}",'])


class InventoryCheck(unittest.TestCase):
    def test_r9_the_repository_passes(self):
        p = subprocess.run(["bash", ARCHIVED_REPO], cwd=ROOT, capture_output=True, text=True, env=GIT_ENV)
        self.assertEqual((p.returncode, p.stdout.strip()), (0, "PASS: no build file names kapp667/use4llm-plugins"), p.stdout)

    def test_r10_every_class_of_the_scope_is_flagged_with_its_line(self):
        tmp = scratch(IN_SCOPE)
        try:
            code, out = archived_repo(tmp)
            self.assertEqual(code, 1, out)
            self.assertEqual(sorted(x for x in out.splitlines() if NAMED in x),
                             sorted(f"{p}:2:uses {NAMED}" for p in IN_SCOPE), out)
        finally:
            shutil.rmtree(tmp)

    def test_r10_the_same_string_outside_the_scope_is_not_flagged(self):
        tmp = scratch(OUTSIDE)
        try:
            self.assertEqual(archived_repo(tmp), (0, "PASS: no build file names kapp667/use4llm-plugins\n"))
        finally:
            shutil.rmtree(tmp)

    def test_r11_run_all_expects_the_repository_to_pass_and_the_archived_tree_to_fail(self):
        lines = read(CHECKS + "/run-all.sh").splitlines()
        self.assertIn('run 0 "archived-repo: repository" $C/archived-repo.sh', lines)
        self.assertNotIn('run 1 "archived-repo: repository today" $C/archived-repo.sh', lines)
        self.assertIn('run 1 "archived-repo: tree with the archived URL" $C/archived-repo.sh $I/archived-tree', lines)
        code, out = archived_repo(os.path.join(ROOT, INPUTS, "archived-tree"))
        self.assertEqual(code, 1, out)
        self.assertIn(OLD, out)
        self.assertIn(OLD, read(INPUTS + "/archived-tree/.github/workflows/pr.yml"))

    def test_r11_the_clean_tree_still_passes(self):
        self.assertEqual(archived_repo(os.path.join(ROOT, INPUTS, "clean-tree"))[0], 0)

    def test_r21_the_inventory_states_the_result_of_the_repository(self):
        row = next(x for x in read("plugins/docs/bazel-migration/run/inventory.md").splitlines() if x.startswith("| E11."))
        self.assertIn("The repository: 0 lines", row)


class FaultRow(unittest.TestCase):
    def rows(self):
        return [x.split("\t") for x in read("build/faults/faults.tsv").splitlines()[1:]]

    def test_r12_the_fault_row_names_the_check_and_its_failure_text(self):
        row = next((r for r in self.rows() if r[0] == "u8-archived-url.patch"), None)
        self.assertIsNotNone(row, "no row for u8-archived-url.patch")
        regex, command, origin = row[1:]
        self.assertEqual((command, origin),
                         ("bazel run --config=ci //tools/buildgen -- check", "U8 the archived URL re-added"))

        def matches(line):
            return subprocess.run(["grep", "-Eq", "--", regex], input=line + "\n", text=True).returncode == 0

        finding = "buildgen check: archived-repo: {}line {} names {}"
        for number in (9, 1275):
            line = finding.format("MODULE.bazel: ", number, NAMED)
            self.assertTrue(matches(line), f"{regex!r} does not match {line!r}")
        for line in (finding.format("build/model.toml: ", 1275, NAMED), finding.format("", 1275, NAMED),
                     finding.format("MODULE.bazel: ", 1275, "kapp667/use4llm")):
            self.assertFalse(matches(line), f"{regex!r} matches {line!r}")

    def test_r13_the_patch_puts_the_old_url_back_in_the_model_and_the_module(self):
        text = read("build/faults/u8-archived-url.patch")
        files = re.findall(r"^diff --git a/(\S+) b/", text, re.M)
        self.assertEqual(sorted(files), ["MODULE.bazel", "build/model.toml"])
        self.assertEqual(sorted(re.findall(r'^\+.*"(https://\S+)"', text, re.M)), [OLD, OLD])
        self.assertEqual(sorted(re.findall(r'^-.*"(https://\S+)"', text, re.M)), [NEW, NEW])

    def test_r17_every_patch_applies_to_the_tree(self):
        patches = sorted(glob.glob(os.path.join(ROOT, "build/faults/*.patch")))
        self.assertIn("u8-archived-url.patch", [os.path.basename(p) for p in patches])
        for p in patches:
            r = subprocess.run(["git", "apply", "--check", p], cwd=ROOT, capture_output=True, text=True, env=GIT_ENV)
            self.assertEqual(r.returncode, 0, f"{os.path.basename(p)}: {r.stderr}")


if __name__ == "__main__":
    unittest.main()
