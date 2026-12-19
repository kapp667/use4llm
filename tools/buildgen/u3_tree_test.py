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
SRC = "$TEST_SRCDIR/_main"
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
        callers = [x for x in git("grep", "-l", "check-surefire-reports", "--", ".", ":(exclude)tools/buildgen/*_test.py") if not x.startswith("plugins/docs/")]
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


def glob_regex(g):
    out, i = "", 0
    while i < len(g):
        if g.startswith("**/", i):
            out += "(?:.*/)?"
            i += 3
        elif g.startswith("**", i):
            out += ".*"
            i += 2
        elif g[i] == "*":
            out += "[^/]*"
            i += 1
        else:
            out += re.escape(g[i])
            i += 1
    return re.compile(out + "$")


def covered(m, rel):
    """True when a glob of the module's `inputs` (repository-relative) matches the tracked file."""
    return any(glob_regex(g).match(rel) for g in m.get("inputs", []))


class LotB(unittest.TestCase):
    def test_b1_b2_no_test_names_a_target_folder_or_a_parent_folder_by_path(self):
        for pkg, name, r in junit_targets():
            values = list((r.get("sysprops") or {}).values()) + list((r.get("env") or {}).values())
            for v in values:
                self.assertFalse(re.match(r"(\.\./|target(/|$))", v), f"//{pkg}:{name} gives the path {v}")

    def test_b5_the_drift_test_finds_the_files_it_reads_by_path(self):
        m = module(model(), "plugins/TlaPlugin")
        for rel in ("plugins/TlaPlugin/useplugin.xml", "plugins/TlaPlugin/model/tla-plugin.use"):
            self.assertTrue(covered(m, rel), rel)
        src = tracked("plugins/TlaPlugin/src/main/java/*.java")[:1] or tracked("plugins/TlaPlugin/src/main/java/**/*.java")[:1]
        self.assertTrue(src and covered(m, src[0]), src)

    def test_b6_the_bounds_test_reads_the_oracle_scripts_from_the_runfiles_root(self):
        m = module(model(), "plugins/ModelValidator/oracle")
        r = {n: x for p, n, x in junit_targets() if p == "plugins/ModelValidator/oracle"}["unit_BoundsTest"]
        self.assertEqual(r["sysprops"]["repo"], "$TEST_SRCDIR/_main")
        self.assertTrue(covered(m, "ci/oracle/bounds-tests/run.sh"))

    def test_b7_the_test_only_module_has_a_policy_target_and_no_deferred_row(self):
        self.assertIn("policy", rules(read("plugins/use-skill-checks/BUILD.bazel")))
        for d in model().get("deferred", []):
            self.assertNotEqual(d["module"], "plugins/use-skill-checks", d)

    def test_b9_every_input_and_sysprop_value_is_in_expected_json(self):
        text = read("build/generated/expected.json")
        for m in model()["module"]:
            for g in m.get("inputs", []):
                self.assertIn(g, text, f"{m['path']} inputs {g}")
        for pkg, name, r in junit_targets():
            for v in (r.get("sysprops") or {}).values():
                if v.startswith("$TEST_SRCDIR"):
                    self.assertIn(v, text, f"//{pkg}:{name} sysprop {v}")


class LotC(unittest.TestCase):
    TEST_RULES = ("py_test", "sh_test", "java_test", "junit5_test")
    HOME_MODULES = ("plugins/TlaPlugin", "plugins/TlaPlugin/checks", "plugins/use-skill-checks", "plugins/ModelValidator/oracle")

    def test_c1_c2_the_use_home_rule_and_target_exist(self):
        self.assertTrue(exists("build/rules/use_home.bzl"))
        self.assertEqual(rules(read("use-assembly/BUILD.bazel"))["use_home"]["_rule"], "use_home")

    def test_c6_each_use_home_that_a_test_names_is_a_use_home_target_of_use_assembly(self):
        homes = {n for n, r in rules(read("use-assembly/BUILD.bazel")).items() if r["_rule"] == "use_home"}
        named = {h for m in model()["module"] for suite in m["tests"].values()
                 for v in list(suite["sysprops"].values()) + list(suite.get("env", {}).values())
                 for h in re.findall(r"@runfiles/use-assembly/(use_home\w*)", v)}
        self.assertTrue(named, "no test names a use_home")
        self.assertLessEqual(named, homes)

    def test_c6_each_it_target_of_such_a_module_carries_the_use_home_and_names_it_in_the_runfiles(self):
        found = 0
        for pkg, name, r in junit_targets():
            if pkg in self.HOME_MODULES and name.startswith("it_"):
                found += 1
                self.assertIn("//use-assembly:use_home", str(r), f"//{pkg}:{name}")
                self.assertTrue(r["sysprops"].get("tla.use.home", SRC + "/").startswith(SRC + "/"), f"//{pkg}:{name}")
        self.assertGreater(found, 20, "TlaPlugin alone has 27 it classes")

    def test_c7_the_downloaded_tla_tools_jar_is_data_of_the_it_targets_that_ran_it(self):
        found = 0
        for pkg, name, r in junit_targets():
            if "tla.tlc.jar" in (r.get("sysprops") or {}):
                found += 1
                data = {k: v for k, v in r.items() if k not in ("sysprops", "env")}
                self.assertIn("tla2tools", str(data), f"//{pkg}:{name}")
        self.assertGreater(found, 0)

    def test_c4_the_tests_start_the_java_of_the_test_jvm(self):
        text = read("plugins/TlaPlugin/src/test/java/org/tzi/use/tla/support/Env.java")
        self.assertIn('System.getProperty("java.home")', text)
        self.assertNotIn('List.of("java"', text)

    def test_c10_the_failsafe_report_script_is_deleted_with_every_caller(self):
        self.assertFalse(exists("ci/check-failsafe-reports.sh"))
        callers = [x for x in git("grep", "-l", "check-failsafe-reports", "--", ".", ":(exclude)tools/buildgen/*_test.py") if not x.startswith("plugins/docs/")]
        self.assertEqual(callers, [])

    def test_c11_the_ci_test_step_runs_every_target_at_the_pr_level(self):
        steps = [l for l in read(".github/workflows/pr.yml").splitlines() if "bazel test" in l and "gate-pr" in l]
        self.assertTrue(any("//..." in l.split() for l in steps), steps)
        self.assertFalse(any("//build/..." in l.split() for l in steps), steps)

    def test_b8_no_deferred_row_is_left_for_u3(self):
        self.assertEqual([d for d in model().get("deferred", []) if d["unit"] == "U3"], [])

    def test_c13_every_test_rule_of_every_package_has_exactly_one_gate_tag_and_none_is_manual(self):
        seen = 0
        for f in tracked("*BUILD.bazel"):
            for name, r in rules(read(f)).items():
                tags = r.get("tags") or []
                if r["_rule"] not in self.TEST_RULES or "host" in tags:
                    continue
                seen += 1
                self.assertEqual(len([t for t in tags if t.startswith("gate-")]), 1, f"{f}:{name} {tags}")
                self.assertNotIn("manual", tags, f"{f}:{name}")
        self.assertGreater(seen, 100)


if __name__ == "__main__":
    unittest.main()
