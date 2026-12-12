"""Claims of lots A, B and C (spec 3.2 to 3.4) that the committed tree itself answers: the model,
the generated files, the workflow and the log. Claims that need a running Bazel (a planted source
that must fail to compile, a jar entry list) are the check targets of the tree and the hidden
scripts.

The checkout comes from $U1_SOURCE_ROOT, as for u1_tree_test (the host sandbox hides the tree).
"""
import ast
import json
import os
import re
import subprocess
import tomllib
import unittest

ROOT = os.environ.get("U1_SOURCE_ROOT", "")
GIT_ENV = {**os.environ, "GIT_CONFIG_COUNT": "1", "GIT_CONFIG_KEY_0": "safe.directory", "GIT_CONFIG_VALUE_0": "*"}
EP = "com.google.errorprone:error_prone_core"
DATAFLOW = "io.github.eisop:dataflow-errorprone"
FLAGS = ["-XepOpt:CheckReturnValue:Packages=org.tzi.use.tla", "-Xep:CheckReturnValue:ERROR", "-Xep:UnusedVariable:ERROR"]
PLUGIN_ARG = "-Xplugin:ErrorProne " + " ".join(FLAGS)
TLA = "plugins/TlaPlugin"


def read(rel):
    with open(os.path.join(ROOT, rel)) as f:
        return f.read()


def tracked(pattern):
    p = subprocess.run(["git", "ls-files", pattern], cwd=ROOT, capture_output=True, text=True, env=GIT_ENV)
    assert p.returncode == 0, p.stderr
    return p.stdout.split()


def model():
    return tomllib.loads(read("build/model.toml"))


def module(m, path):
    return next(x for x in m["module"] if x["path"] == path)


def rules(text):
    """{name: {keyword: literal or None}} of every named call of a BUILD file."""
    out = {}
    for node in ast.parse(text).body:
        if isinstance(node, ast.Expr) and isinstance(node.value, ast.Call):
            vals = {}
            for k in node.value.keywords:
                try:
                    vals[k.arg] = ast.literal_eval(k.value)
                except ValueError:
                    vals[k.arg] = None
            if "name" in vals:
                out[vals["name"]] = {**vals, "_rule": ast.unparse(node.value.func)}
    return out


class Root(unittest.TestCase):
    def test_the_checkout_is_given(self):
        self.assertTrue(os.path.isfile(os.path.join(ROOT, "build", "model.toml")), "set U1_SOURCE_ROOT to the checkout")


class LotA(unittest.TestCase):
    def test_a1_the_model_carries_error_prone_and_lint_of_tla_plugin_only(self):
        for m in model()["module"]:
            jv = m["javac"]
            if m["path"] == TLA:
                self.assertTrue(jv["errorprone"])
                self.assertEqual(jv["ep_flags"], FLAGS)
                self.assertEqual(jv["ep_path"], [EP, DATAFLOW])
                self.assertTrue(jv["lint_werror"])
                self.assertEqual(jv["processors"], [])
            else:
                self.assertFalse(jv["errorprone"], m["path"])
                self.assertFalse(jv["lint_werror"], m["path"])

    def test_a5_the_tla_plugin_library_is_built_with_error_prone_and_lint(self):
        b = rules(read(TLA + "/BUILD.bazel"))
        self.assertEqual(b["TlaPlugin"]["plugins"], ["//build/java:errorprone"])
        self.assertEqual(b["TlaPlugin"]["javacopts"],
                         ["-Xlint:all", "-Werror", "-XDcompilePolicy=simple", "--should-stop=ifError=FLOW", "'" + PLUGIN_ARG + "'"])

    def test_a5_only_that_library_has_the_plugin_or_lint(self):
        found = []
        for f in tracked("*BUILD.bazel"):
            for name, r in rules(read(f)).items():
                copts = r.get("javacopts") or []
                if "//build/java:errorprone" in (r.get("plugins") or []) or "-Werror" in copts or any("Xplugin" in o for o in copts):
                    found.append(f"{f}:{name}")
        self.assertEqual(found, [TLA + "/BUILD.bazel:TlaPlugin"])

    def test_a11_expected_json_records_the_flags_and_the_locked_versions(self):
        got = json.loads(read("build/generated/expected.json"))["modules"][TLA]
        self.assertTrue(got["errorprone"])
        self.assertEqual(got["errorprone_version"], "2.41.0")
        self.assertEqual(got["javacopts"], ["-Xlint:all", "-Werror", "-XDcompilePolicy=simple", "--should-stop=ifError=FLOW", PLUGIN_ARG])
        self.assertEqual([x.rsplit(":", 1)[0] for x in got["ep_path"]], [EP, DATAFLOW])
        self.assertEqual(got["ep_path"][0].rsplit(":", 1)[1], "2.41.0")

    def test_o2_the_toolchain_exports_the_ten_javac_packages(self):
        """A10 guard. Passes at the U1 head: without these, Error Prone fails with IllegalAccessError."""
        text = read("build/java/BUILD.bazel")
        for pkg in "api code comp file main model parser processing tree util".split():
            self.assertIn(f"--add-exports=jdk.compiler/com.sun.tools.javac.{pkg}=ALL-UNNAMED", text)

    def test_a14_the_ci_job_runs_ep_aquery_on_a_dump_with_param_files_after_the_build(self):
        wf = read(".github/workflows/pr.yml")
        for needle in ("--include_param_files", "//build:ep_aquery"):
            self.assertIn(needle, wf)
        build = re.search(r"bazel build[^\n]*//\.\.\.", wf)
        self.assertIsNotNone(build, "the ci job builds //...")
        self.assertLess(build.start(), wf.index("//build:ep_aquery"), "the check follows the build step")

    def test_a15_gate_test_is_a_hermetic_pr_test(self):
        b = rules(read(TLA + "/BUILD.bazel"))
        self.assertIn("gate_test", b)
        self.assertEqual(b["gate_test"]["_rule"], "sh_test")
        self.assertIn("gate-pr", b["gate_test"]["tags"])
        self.assertNotIn("curl", read(TLA + "/gate.sh"), "no network call: the jars come from the locks")

    def test_a16_model_validator_carries_proc_none_and_both_deferred_rows_are_gone(self):
        m = model()
        self.assertTrue(module(m, "plugins/ModelValidator")["javac"]["proc_none"])
        self.assertEqual(rules(read("plugins/ModelValidator/BUILD.bazel"))["ModelValidator"]["javacopts"], ["-proc:none"])
        rows = [(d["module"], d["item"]) for d in m.get("deferred", [])]
        for gone in ("maven-compiler-plugin/proc", "maven-compiler-plugin/createMissingPackageInfoClass"):
            self.assertNotIn(("plugins/ModelValidator", gone), rows)

    def test_r5_the_package_configuration_deviation_is_logged_with_its_two_citations(self):
        log = read("plugins/docs/bazel-migration/run/decisions.tsv")
        self.assertIn("java_package_configuration.bzl:95-122", log)
        self.assertIn("java_common_internal.bzl:53-55", log)


class LotB(unittest.TestCase):
    def uncovered(self):
        return [u["glob"] for u in model().get("uncovered", []) if u.get("until") == "U2"]

    def test_b7_the_two_module_descriptors_are_covered_by_the_generator(self):
        left = self.uncovered()
        for g in ("use-core/src/main/java/module-info.java", "use-gui/src/main/java/module-info.java"):
            self.assertNotIn(g, left)

    def test_b8_release_entries_test_is_a_pr_test_on_two_jars_and_names_the_other_two_pending(self):
        b = rules(read("use-assembly/BUILD.bazel"))
        self.assertIn("release_entries_test", b)
        self.assertIn("gate-pr", b["release_entries_test"]["tags"])
        text = read("use-assembly/BUILD.bazel")
        for jar in ("//use-core:use-core", "//plugins/TlaPlugin:TlaPlugin"):
            self.assertIn(jar, text)

    def test_b8_tla_plugin_ships_its_descriptor(self):
        """F2: Maven adds useplugin.xml from the module folder; the Bazel jar lacked it."""
        self.assertIn("useplugin.xml", read(TLA + "/BUILD.bazel"))

    def test_b8_the_baseline_entry_lists_are_kept(self):
        for f in ("use-core-7.5.0.jar.txt", "TlaPlugin.jar.txt"):
            self.assertIn(f, [os.path.basename(x) for x in tracked("build/baseline/entries/*")])


class LotC(unittest.TestCase):
    CHECKSTYLE_URL = "https://github.com/checkstyle/checkstyle/releases/download/checkstyle-10.21.1/checkstyle-10.21.1-all.jar"
    CHECKSTYLE_SHA = "bbcdb8f2a30c1d10715a4ed5a45ae2a5d2d049b7002f70292ed0906ba4f2309e"

    def test_c1_checkstyle_is_a_locked_download(self):
        rows = [d for d in model().get("download", []) if d["name"] == "checkstyle_all"]
        self.assertEqual(len(rows), 1)
        self.assertEqual((rows[0]["url"], rows[0]["sha256"]), (self.CHECKSTYLE_URL, self.CHECKSTYLE_SHA))
        mod = read("MODULE.bazel")
        self.assertRegex(mod, r'name\s*=\s*"checkstyle_all"')
        self.assertIn(self.CHECKSTYLE_SHA, mod)

    def test_c2_the_tla_plugin_checkstyle_config_is_in_the_model(self):
        self.assertEqual(module(model(), TLA)["checkstyle"], "checkstyle.xml")
        self.assertEqual(rules(read(TLA + "/BUILD.bazel"))["policy"]["checkstyle_config"], "checkstyle.xml")

    def test_c6_the_planted_sources_are_covered_and_gate_test_runs_checkstyle_from_the_lock(self):
        self.assertNotIn("plugins/TlaPlugin/src/test/planted/**", [u["glob"] for u in model().get("uncovered", []) if u.get("until") == "U2"])
        self.assertIn("@checkstyle_all//file", read(TLA + "/BUILD.bazel"))

    def test_c7_c8_each_policy_call_carries_the_classpaths_of_the_model(self):
        """The data side of module_policy (b): the rule compares the real classpaths with these lists.
        Passes at the U1 head, where the lists are generated already."""
        for m in model()["module"]:
            if not os.path.isfile(os.path.join(ROOT, m["path"], "BUILD.bazel")):
                continue
            policy = rules(read(m["path"] + "/BUILD.bazel")).get("policy")
            if policy is None:
                continue
            self.assertEqual(policy.get("runtime_classpath") or [], m["classpath"]["runtime"], m["path"])
            self.assertEqual(policy.get("test_classpath") or [], m["classpath"]["test"], m["path"])

    def test_c5_the_build_runs_validation_actions(self):
        """Guard, passes at the U1 head: --norun_validations would silence the JPMS and Checkstyle actions."""
        self.assertNotIn("norun_validations", read(".bazelrc"))


if __name__ == "__main__":
    unittest.main()
