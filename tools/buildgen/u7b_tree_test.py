"""Claims of U7 lot B (spec 3) that the committed tree itself answers: the upstream intake and watch workflows under Bazel,
the shape test without its exemption for `upstream-*.yml`, and the records of the two deviations from the shape.

The shape test is run on a scratch copy of the workflow folder with one more workflow, so the claim is what a user sees:
the exit status and the line on standard error. The checkout comes from $U1_SOURCE_ROOT, as for u6b_tree_test.
"""
import os
import re
import shutil
import subprocess
import sys
import tempfile
import unittest

from tools.buildgen.u4_tree_test import ROOT, read
from tools.buildgen.u6b_tree_test import CONTAINER, WORKFLOWS, jobs

PICK_CHECKS = ("//ci:hygiene", "//ci:role_split", "//ci:tla_base", "//ci:upstream_pom_sync")
BY_PATH = ("ci/hygiene.sh", "ci/check-role-split.sh", "ci/tla-base-check.sh")
MAVEN_STEP = "      - run: mvn verify\n"


def shape_test(extra_workflow=None):
    """Runs ci/workflow_shape_test.py on the workflows of the tree, plus `extra_workflow` (name, text)."""
    tmp = tempfile.mkdtemp(prefix="shape-")
    try:
        wf = os.path.join(tmp, "wf")
        shutil.copytree(os.path.join(ROOT, WORKFLOWS), wf, ignore=shutil.ignore_patterns("BUILD.bazel"))
        if extra_workflow:
            with open(os.path.join(wf, extra_workflow[0]), "w") as f:
                f.write(extra_workflow[1])
        files = sorted(os.path.join(wf, x) for x in os.listdir(wf) if x.endswith(".yml"))
        p = subprocess.run([sys.executable, os.path.join(ROOT, "ci", "workflow_shape_test.py"), *files,
                            "--bazelrc", os.path.join(ROOT, ".bazelrc"), "--outside", os.path.join(ROOT, "ci", "outside-bazel.tsv")],
                           capture_output=True, text=True)
        return p
    finally:
        shutil.rmtree(tmp)


def pick_job():
    return jobs("upstream-intake.yml")["pick"]


class IntakeWorkflow(unittest.TestCase):
    def test_b1_the_pick_job_runs_in_the_pinned_container_with_privileged(self):
        text = pick_job()
        self.assertRegex(text, r"(?m)^\s+image: " + CONTAINER + "$")
        self.assertRegex(text, r"(?m)^\s+options: --privileged$")

    def test_b2_the_conflict_path_runs_the_generator_through_bazel(self):
        script = read("ci/upstream-intake.sh")
        line = next((x for x in script.splitlines() if "import-pom" in x and "echo" not in x), None)
        self.assertIsNotNone(line, "no line of the script calls import-pom")
        self.assertRegex(script, r"BUILDGEN:-bazel run [^}]*//tools/buildgen --")

    def test_b3_the_light_checks_run_as_bazel_targets_not_by_path(self):
        text = pick_job()
        for target in PICK_CHECKS:
            self.assertRegex(text, r"bazel run --config=ci " + re.escape(target) + r"\b", target)
        for path in BY_PATH:
            self.assertNotIn(path, text)

    def test_b4_no_cherry_pick_resolves_a_pom_conflict_by_strategy(self):
        for text in (read("ci/upstream-intake.sh"), read(f"{WORKFLOWS}/upstream-intake.yml")):
            for line in text.splitlines():
                if "cherry-pick" in line and not line.lstrip().startswith("#"):
                    self.assertNotRegex(line, r"(\s-X\b|--strategy|-Xtheirs|-Xours)", line)

    def test_b5_a_red_check_still_opens_the_pull_request(self):
        text = jobs("upstream-intake.yml")["open-pr"]
        cond = re.search(r"(?m)^    if: (.+)$", text)
        self.assertIsNotNone(cond, "open-pr has no `if:`: GitHub then skips it when `checks` fails")
        self.assertRegex(cond.group(1), r"!cancelled\(\)|always\(\)")
        self.assertIn("needs.pick.result == 'success'", cond.group(1))


class ShapeTest(unittest.TestCase):
    def test_b6_the_shape_test_passes_on_the_workflows_of_the_tree(self):
        p = shape_test()
        self.assertEqual((p.returncode, p.stderr), (0, ""))

    def test_b6_a_workflow_named_upstream_x_that_calls_maven_fails(self):
        p = shape_test(("upstream-x.yml", "name: x\non: push\njobs:\n  a:\n    runs-on: ubuntu-latest\n    steps:\n" + MAVEN_STEP))
        self.assertEqual(p.returncode, 1, p.stdout + p.stderr)
        self.assertRegex(p.stderr, r"(?m)^upstream-x\.yml:\d+: calls Maven$")

    def test_b6_the_same_workflow_with_another_name_fails_the_same_way(self):
        p = shape_test(("other.yml", "name: x\non: push\njobs:\n  a:\n    runs-on: ubuntu-latest\n    steps:\n" + MAVEN_STEP))
        self.assertEqual(p.returncode, 1, p.stdout + p.stderr)
        self.assertRegex(p.stderr, r"(?m)^other\.yml:\d+: calls Maven$")


class Records(unittest.TestCase):
    def rows(self):
        return [r.split("\t") for r in read("plugins/docs/bazel-migration/run/decisions.tsv").splitlines()]

    def test_b10_two_deviations_name_the_table_and_the_two_argument_form(self):
        deviations = [r[2] for r in self.rows() if len(r) > 2 and r[2].startswith("deviation:")]
        self.assertTrue(any("upstream_pom" in d for d in deviations), "no deviation row for the table")
        self.assertTrue(any("import-pom" in d for d in deviations), "no deviation row for the form of import-pom")

    def test_b10_the_shape_describes_the_table_and_the_form(self):
        text = read("plugins/docs/bazel-migration/shape.md")
        self.assertIn("[upstream_pom]", text)
        self.assertRegex(text, r"import-pom <pom path> <blob>")


if __name__ == "__main__":
    unittest.main()
