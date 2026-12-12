"""Lot B of U3 (spec 3.3): what the generator writes for the paths a test names (B1, B2, B9) and the
test-classpath policy of a module with no main library (B7).

A refusal is observed as in refusal_test: exit status 2, a `buildgen: refused:` line that names the
key path, nothing written. A generated BUILD file is read as data: a rule is a name and its keyword
arguments.
"""
import json
import os
import unittest

from tools.buildgen import testlib as T
from tools.buildgen.u3a_generate_test import FIXTURE, generated, lib, refusal, tree, rules

SRC = "$TEST_SRCDIR/_main"


def unit(**kw):
    def mutate(m):
        lib(m)["tests"]["unit"].update(kw)
    return mutate


def unit_rule(files=None, **kw):
    return generated(files, unit(**kw))["unit_LibTest"]


class TargetPathsMapToTestTmpdir(unittest.TestCase):
    """B1: a path under `target/` that Maven gave a test is a path in the test's own writable folder."""

    @classmethod
    def setUpClass(cls):
        cls.r = unit_rule(sysprops={"plain": "target", "cache": "target/mv-cache", "work": "target/work-${surefire.forkNumber}"},
                          env={"TMPDIR": "target", "MV_CACHE": "target/mv-cache"})

    def test_b1_a_bare_target_value_becomes_the_test_tmpdir(self):
        self.assertEqual(self.r["sysprops"]["plain"], "$TEST_TMPDIR")
        self.assertEqual(self.r["env"]["TMPDIR"], "$TEST_TMPDIR")

    def test_b1_a_path_below_target_keeps_its_rest(self):
        self.assertEqual(self.r["sysprops"]["cache"], "$TEST_TMPDIR/mv-cache")
        self.assertEqual(self.r["env"]["MV_CACHE"], "$TEST_TMPDIR/mv-cache")

    def test_b1_a_fork_number_is_dropped_because_one_test_has_one_folder(self):
        self.assertEqual(self.r["sysprops"]["work"], "$TEST_TMPDIR/work")


class ModuleRelativePathsMapToRunfiles(unittest.TestCase):
    """B2: a tracked file or folder a test reads by path is read from the runfiles, and is a test input."""

    FILES = {}

    def setUp(self):
        self.t = None

    def rule(self, **sysprops):
        t = tree(mutate=unit(sysprops=sysprops))
        t.write("other.txt", "x\n")
        t.commit("other")
        r = t.run()
        self.assertEqual(r.code, 0, r.text)
        self.t = t
        return rules(t.read("lib/BUILD.bazel"))["unit_LibTest"]

    def test_b2_a_tracked_file_of_the_module_maps_to_its_runfiles_path_and_joins_the_inputs(self):
        r = self.rule(res="src/main/resources/lib.properties")
        self.assertEqual(r["sysprops"]["res"], SRC + "/lib/src/main/resources/lib.properties")
        self.assertIn("src/main/resources/lib.properties", json.dumps(r.get("inputs")))

    def test_b2_a_tracked_folder_maps_to_its_runfiles_path(self):
        r = self.rule(res="src/main/resources")
        self.assertEqual(r["sysprops"]["res"], SRC + "/lib/src/main/resources")
        self.assertIn("src/main/resources", json.dumps(r.get("inputs")))

    def test_b2_a_path_above_the_module_is_normalized(self):
        r = self.rule(other="../other.txt")
        self.assertEqual(r["sysprops"]["other"], SRC + "/other.txt")
        self.assertIn("other.txt", json.dumps(r.get("inputs")))

    def test_b2_the_repository_root_maps_to_the_runfiles_root(self):
        self.assertEqual(self.rule(repo="..")["sysprops"]["repo"], SRC)

    def test_b2_a_file_that_is_not_tracked_and_not_under_target_is_refused(self):
        refusal(self, unit(sysprops={"missing": "src/main/resources/absent.properties"}), "module[lib].tests.unit.sysprops.missing")

    def test_b9_expected_json_lists_every_mapped_value_so_that_check_audits_it(self):
        t = tree(mutate=unit(sysprops={"cache": "target/mv-cache", "res": "src/main/resources/lib.properties"},
                             env={"TMPDIR": "target"}))
        self.assertEqual(t.run().code, 0)
        text = t.read("build/generated/expected.json")
        for value in ("$TEST_TMPDIR/mv-cache", SRC + "/lib/src/main/resources/lib.properties"):
            self.assertIn(json.dumps(value)[1:-1], text)

    def test_d2_an_inputs_glob_that_matches_no_tracked_file_is_refused(self):
        refusal(self, lambda m: lib(m).update(inputs=["nothing/**/*.txt"]), "module[lib].inputs")

    def test_d2_each_inputs_match_becomes_data_of_every_test_target_of_the_module(self):
        b = generated(mutate=lambda m: lib(m).update(inputs=["lib/src/main/resources/**"]))
        for name, r in b.items():
            if r["_rule"] == "junit5_test":
                self.assertIn("src/main/resources", json.dumps(r.get("inputs")), name)


class TestOnlyModulePolicy(unittest.TestCase):
    """B7: a module with tests and no main library still compares its test classpath with the model."""

    def test_b7_a_module_without_main_sources_gets_a_policy_target_over_its_test_classpath(self):
        def mutate(m):
            jv = lib(m)
            jv["sources"]["main"] = []
            jv["sources"]["resources"] = []
            jv["javac"]["processors"] = []
            jv["deps"] = [d for d in jv["deps"] if d["scope"] == "test"]
            jv["classpath"]["runtime"] = []
        t = T.Tree(FIXTURE, subdir="input")
        for f in ("lib/src/main/java/org/example/Lib.java", "lib/src/main/resources/lib.properties"):
            os.remove(t.path(f))
        m = t.model()
        mutate(m)
        t.set_model(m, commit=False)
        t.commit("test-only")
        r = t.run()
        self.assertEqual(r.code, 0, r.text)
        b = rules(t.read("lib/BUILD.bazel"))
        self.assertIn("policy", b)
        self.assertEqual(b["policy"]["_rule"], "module_policy")
        self.assertIn("junit:junit:4.13.2", b["policy"]["test_classpath"])
        self.assertNotIn("lib", b, "no main library is built")


if __name__ == "__main__":
    unittest.main()
