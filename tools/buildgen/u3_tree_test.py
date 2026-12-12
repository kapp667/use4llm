"""Claims of U3 (spec 3) that the committed tree itself answers: the model, the generated files, the
workflow and the deleted scripts. Claims that need a running Bazel (a planted class that must fail,
a launcher from another resolution) are the hidden checks and the targets of the tree.

The checkout comes from $U1_SOURCE_ROOT, as for u1_tree_test (the host sandbox hides the tree).
"""
import ast
import os
import re
import subprocess
import tomllib
import unittest

ROOT = os.environ.get("U1_SOURCE_ROOT", "")
GIT_ENV = {**os.environ, "GIT_CONFIG_COUNT": "1", "GIT_CONFIG_KEY_0": "safe.directory", "GIT_CONFIG_VALUE_0": "*"}
MV = "plugins/ModelValidator"
CORE = "use-core"
PARSER = "src/test/resources/org/tzi/use/parser"
EXAMPLES = "src/main/resources/examples"


def read(rel):
    with open(os.path.join(ROOT, rel)) as f:
        return f.read()


def exists(rel):
    return os.path.exists(os.path.join(ROOT, rel))


def git(*args):
    p = subprocess.run(["git", *args], cwd=ROOT, capture_output=True, text=True, env=GIT_ENV)
    assert p.returncode in (0, 1), p.stderr
    return p.stdout.split("\n")[:-1] if p.stdout else []


def tracked(pattern):
    return git("ls-files", pattern)


def model():
    return tomllib.loads(read("build/model.toml"))


def module(m, path):
    return next(x for x in m["module"] if x["path"] == path)


def rules(text):
    """{name: {keyword: literal, or the source text when it is not a literal}} of every named call."""
    out = {}
    for node in ast.parse(text).body:
        if isinstance(node, ast.Expr) and isinstance(node.value, ast.Call):
            vals = {}
            for k in node.value.keywords:
                try:
                    vals[k.arg] = ast.literal_eval(k.value)
                except ValueError:
                    vals[k.arg] = ast.unparse(k.value)
            if "name" in vals:
                out[vals["name"]] = {**vals, "_rule": ast.unparse(node.value.func)}
    return out


def junit_targets():
    """[(package, name, rule)] of every junit5_test of every committed BUILD file."""
    return [(os.path.dirname(f), n, r) for f in tracked("*BUILD.bazel")
            for n, r in rules(read(f)).items() if r["_rule"] == "junit5_test"]


class Root(unittest.TestCase):
    def test_the_checkout_is_given(self):
        self.assertTrue(os.path.isfile(os.path.join(ROOT, "build", "model.toml")), "set U1_SOURCE_ROOT to the checkout")


class LotA(unittest.TestCase):
    def test_a8_the_surefire_report_script_is_deleted_with_every_caller(self):
        self.assertFalse(exists("ci/check-surefire-reports.py"))
        callers = [x for x in git("grep", "-l", "check-surefire-reports") if not x.startswith("plugins/docs/")]
        self.assertEqual(callers, [])

    def test_a1_every_resolution_has_a_runner(self):
        self.assertTrue(exists("build/junit/Runner.java"))
        runners = rules(read("build/junit/BUILD.bazel"))
        for r in model()["resolution"]:
            self.assertIn("runner_" + r["name"], runners)

    def test_a9_model_validator_runs_its_suite(self):
        names = {n: r for p, n, r in junit_targets() if p == MV}
        self.assertEqual(names["unit_TestSuite"]["test_class"], "org.tzi.use.kodkod.transform.ocl.TestSuite")
        self.assertIn(":unit_TestSuite", rules(read(MV + "/BUILD.bazel"))["unit"]["tests"])
        self.assertEqual(module(model(), MV)["tests"]["unit"]["workdir"], "trunk")

    def test_a14_every_test_target_has_exactly_one_gate_tag_and_none_is_manual(self):
        targets = junit_targets()
        self.assertGreater(len(targets), 50, "use-core alone has more than 50 test classes")
        for pkg, name, r in targets:
            tags = r.get("tags") or []
            self.assertEqual([t for t in tags if t.startswith("gate-")].__len__(), 1, f"//{pkg}:{name} {tags}")
            self.assertNotIn("manual", tags, f"//{pkg}:{name}")

    def test_a14_without_a_gate_row_every_it_target_is_gate_pr(self):
        carriers = {g["carrier"] for g in model().get("gate", [])}
        for pkg, name, r in junit_targets():
            if name.startswith("it_") and f"//{pkg}:it" not in carriers:
                self.assertEqual(r["tags"], ["gate-pr"], f"//{pkg}:{name}")

    def test_d1_the_frozen_maven_reports_hold_no_skip_so_no_module_allows_one(self):
        for m in model()["module"]:
            self.assertEqual(m.get("allowed_skips", []), [], m["path"])

    def test_a10_the_prefs_tests_write_under_the_property_and_fall_back_to_target_for_maven(self):
        for f in ("use-core/src/test/java/org/tzi/use/config/UserPrefsLocationTest.java",
                  "use-gui/src/test/java/org/tzi/use/architecture/UserPrefsLocationTest.java"):
            text = read(f)
            self.assertIn('System.getProperty("java.util.prefs.userRoot", "target")', text, f)
            self.assertNotIn('new File("target/', text, f)

    def test_a11_use_compiler_test_reads_runfiles_folders_from_sysprops(self):
        r = rules(read(CORE + "/BUILD.bazel"))["unit_USECompilerTest"]
        self.assertEqual(r["sysprops"]["use.test.resources"], "$TEST_SRCDIR/_main/" + CORE + "/" + PARSER)
        self.assertEqual(r["sysprops"]["use.examples"], "$TEST_SRCDIR/_main/" + CORE + "/" + EXAMPLES)
        self.assertIn(PARSER, str(r["inputs"]))
        self.assertIn(EXAMPLES, str(r["inputs"]))
        text = read(CORE + "/src/test/java/org/tzi/use/parser/USECompilerTest.java")
        self.assertIn("getSystemResource", text, "Maven keeps its class-path lookup")

    def test_a12_a_helper_without_a_test_has_no_target(self):
        self.assertNotIn("unit_TestSystem", rules(read(CORE + "/BUILD.bazel")))


if __name__ == "__main__":
    unittest.main()
