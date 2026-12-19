"""Lot A of U3 (spec 3.1 and 3.2): which classes of a module get a test target (A7), the model key
`allowed_skips` (D1, A3), the gate tag of an `it` target (D3, A14) and the SUITE key
`writable_workdir` (B4), observed on what the generator refuses and writes.

A refusal is observed as in refusal_test: exit status 2, a `buildgen: refused:` line that names
the key path, nothing written. A generated BUILD file is read as data: every Starlark call parses
as a Python call, so a rule is a name and its keyword arguments.
"""
import ast
import unittest

from tools.buildgen import testlib as T

FIXTURE = "golden/library"
PKG = "lib/src/test/java/org/example/"


def rules(text):
    """{name: {keyword: literal, or the source text when it is not a literal}} of every named call of a generated BUILD file."""
    out = {}
    for node in ast.parse(text).body:
        if not (isinstance(node, ast.Expr) and isinstance(node.value, ast.Call)):
            continue
        vals = {}
        for k in node.value.keywords:
            try:
                vals[k.arg] = ast.literal_eval(k.value)
            except ValueError:
                vals[k.arg] = ast.unparse(k.value)
        if "name" in vals:
            vals["_rule"] = ast.unparse(node.value.func)
            out[vals["name"]] = vals
    return out


def lib(m):
    return next(x for x in m["module"] if x["path"] == "lib")


def tree(files=None, mutate=None):
    t = T.Tree(FIXTURE, subdir="input")
    for rel, text in (files or {}).items():
        t.write(PKG + rel, text)
    if mutate:
        m = t.model()
        mutate(m)
        t.set_model(m, commit=False)
    t.commit("change")
    return t


def generated(files=None, mutate=None):
    t = tree(files, mutate)
    r = t.run()
    assert r.code == 0, r.text
    return rules(t.read("lib/BUILD.bazel"))


def junit_tests(b):
    return {n: r for n, r in b.items() if r["_rule"] == "junit5_test"}


def refusal(case, mutate, *needles, files=None):
    t = tree(files, mutate)
    r = t.run()
    case.assertEqual(r.code, 2, r.text)
    lines = T.refusal_lines(r)
    case.assertTrue(lines, "no `buildgen: refused:` line in: " + r.text)
    for n in needles:
        case.assertTrue(any(n in x for x in lines), f"{n!r} not named in {lines}")
    case.assertEqual(t.changed_paths(), [], "a refused run must write nothing")


TEST_BODY = """package org.example;

import org.junit.Test;

public class %s {
    @Test
    public void works() {}
}
"""


class SuiteSelection(unittest.TestCase):
    """A7: a class gets a target when it holds a test, as `check-surefire-reports.py` decided."""

    FILES = {
        "HelperTest.java": "package org.example;\n\npublic class HelperTest {\n    static int helper() { return 1; }\n}\n",
        "AbstractBaseTest.java": "package org.example;\n\nimport org.junit.Test;\n\npublic abstract class AbstractBaseTest {\n    @Test\n    public void inherited() {}\n}\n",
        "OldStyleTest.java": "package org.example;\n\npublic class OldStyleTest extends junit.framework.TestCase {\n    public void testIt() {}\n}\n",
        "AnnotatedTest.java": TEST_BODY % "AnnotatedTest",
    }

    @classmethod
    def setUpClass(cls):
        cls.names = set(junit_tests(generated(cls.FILES)))

    def test_a7_a_class_that_holds_a_test_gets_a_target(self):
        self.assertIn("unit_AnnotatedTest", self.names)
        self.assertIn("unit_OldStyleTest", self.names)
        self.assertIn("unit_LibTest", self.names)

    def test_a7_a_class_without_any_test_gets_no_target(self):
        self.assertNotIn("unit_HelperTest", self.names)

    def test_a7_an_abstract_class_gets_no_target(self):
        self.assertNotIn("unit_AbstractBaseTest", self.names)


class AllowedSkips(unittest.TestCase):
    def test_d1_a_value_that_is_not_a_list_is_refused(self):
        refusal(self, lambda m: lib(m).update(allowed_skips="org.example.LibTest#works"), "module[lib].allowed_skips")

    def test_d1_an_entry_without_a_hash_is_refused(self):
        refusal(self, lambda m: lib(m).update(allowed_skips=["org.example.LibTest"]), "module[lib].allowed_skips")

    def test_d1_an_entry_whose_class_no_suite_selects_is_refused(self):
        refusal(self, lambda m: lib(m).update(allowed_skips=["org.example.NoSuchTest#works"]), "module[lib].allowed_skips")

    def test_d1_an_entry_for_a_selected_class_and_the_class_wildcard_are_accepted(self):
        for entry in ("org.example.LibTest#works", "org.example.LibTest#*"):
            with self.subTest(entry=entry):
                b = generated(mutate=lambda m, e=entry: lib(m).update(allowed_skips=[e]))
                reaches_target = [v for v in b["unit_LibTest"].values() if isinstance(v, (str, list)) and entry in v]
                self.assertTrue(reaches_target, f"{entry} is in no attribute of unit_LibTest: {b['unit_LibTest']}")

    def test_a3_a_module_without_allowed_skips_hands_none_to_its_targets(self):
        b = generated()
        self.assertEqual([v for k, v in b["unit_LibTest"].items() if "skip" in k and v], [])


class GateTags(unittest.TestCase):
    IT = {"LibIT.java": TEST_BODY % "LibIT"}

    def row(self, **kw):
        return {"name": "lib-it", "carrier": "//lib:it", "level": "pr", "decision": "", **kw}

    def tags(self, rows=None):
        def mutate(m):
            if rows is not None:
                m["gate"] = rows
        b = generated(self.IT, mutate)
        return b["unit_LibTest"]["tags"], b["it_LibIT"]["tags"]

    def test_a14_without_a_gate_row_an_it_target_is_gate_pr(self):
        """Maven's PR job runs every Failsafe suite, so the default level is pr."""
        self.assertEqual(self.tags(), (["gate-pr"], ["gate-pr"]))

    def test_d3_a_row_with_level_full_and_a_decision_sets_gate_full(self):
        unit, it = self.tags([self.row(level="full", decision="2026-12-09T00:00:00Z")])
        self.assertEqual((unit, it), (["gate-pr"], ["gate-full"]))

    def test_d3_a_row_on_another_carrier_leaves_the_default(self):
        rows = [self.row(carrier="//lib:unit", level="full", decision="2026-12-09T00:00:00Z")]
        self.assertEqual(self.tags(rows)[1], ["gate-pr"])

    def test_d3_two_rows_for_one_carrier_are_refused(self):
        rows = [self.row(), self.row(name="again")]
        refusal(self, lambda m: m.update(gate=rows), "gate", files=self.IT)

    def test_d3_a_level_other_than_pr_without_a_decision_is_refused(self):
        for level in ("full", "weekly", "release"):
            with self.subTest(level=level):
                refusal(self, lambda m, lv=level: m.update(gate=[self.row(level=lv)]), "gate[lib-it]", files=self.IT)


class WritableWorkdir(unittest.TestCase):
    def test_b4_the_suite_key_is_a_bool_that_defaults_to_false(self):
        generated(mutate=lambda m: lib(m)["tests"]["unit"].update(writable_workdir=True))
        generated(mutate=lambda m: lib(m)["tests"]["unit"].update(writable_workdir=False))

    def test_b4_a_value_that_is_not_a_bool_is_refused(self):
        refusal(self, lambda m: lib(m)["tests"]["unit"].update(writable_workdir="yes"), "module[lib].tests.unit.writable_workdir")


class ClassSizes(unittest.TestCase):
    """The suite key `sizes`: the Bazel size of one test class, over the size of its suite."""

    def test_a_class_listed_in_sizes_gets_its_own_size_and_the_others_keep_the_suite_size(self):
        files = {"SlowTest.java": TEST_BODY % "SlowTest"}

        def sized(m):
            lib(m)["tests"]["unit"].update(size="small", sizes={"org.example.SlowTest": "large"})
        b = junit_tests(generated(files, sized))
        self.assertEqual(b["unit_SlowTest"]["size"], "large")
        self.assertEqual(b["unit_LibTest"]["size"], "small")

    def test_a_class_that_is_not_in_the_suite_is_refused(self):
        refusal(self, lambda m: lib(m)["tests"]["unit"].update(sizes={"org.example.NoSuchTest": "large"}),
                "module[lib].tests.unit.sizes.org.example.NoSuchTest")

    def test_a_size_bazel_does_not_know_is_refused(self):
        refusal(self, lambda m: lib(m)["tests"]["unit"].update(sizes={"org.example.LibTest": "huge"}),
                "module[lib].tests.unit.sizes.org.example.LibTest")


class ClassSysprops(unittest.TestCase):
    """The suite key `class_sysprops`: sysprops, and the files they name, that only one test class reads."""

    def test_only_the_listed_class_gets_the_sysprop_and_its_file(self):
        files = {"PlanTest.java": TEST_BODY % "PlanTest", "plan.txt": "plan\n"}

        def own(m):
            lib(m)["tests"]["unit"].update(class_sysprops={"org.example.PlanTest": {"plan": "src/test/java/org/example/plan.txt"}})
        b = junit_tests(generated(files, own))
        self.assertIn("plan", b["unit_PlanTest"]["sysprops"])
        self.assertIn("plan.txt", str(b["unit_PlanTest"]["inputs"]))
        self.assertNotIn("plan", b["unit_LibTest"]["sysprops"])
        self.assertNotIn("plan.txt", str(b["unit_LibTest"].get("inputs", "")))

    def test_a_class_that_is_not_in_the_suite_is_refused(self):
        refusal(self, lambda m: lib(m)["tests"]["unit"].update(class_sysprops={"org.example.NoSuchTest": {"x": "y"}}),
                "module[lib].tests.unit.class_sysprops.org.example.NoSuchTest")


class ItLeftOut(unittest.TestCase):
    def test_c10_a_tracked_it_class_that_no_suite_selects_is_refused(self):
        """The predicate of `ci/check-failsafe-reports.sh`: an `*IT.java` with no `it` target."""
        files = {"LeftOutIT.java": TEST_BODY % "LeftOutIT"}
        refusal(self, lambda m: lib(m)["tests"]["it"].update(includes=[]), "LeftOutIT", files=files)


NAMES = """package org.example;

import org.junit.Test;

public class %s {
    @Test
    public void works() { new %s(); }
}
"""


class TestClassLibraries(unittest.TestCase):
    """Each test class compiles in a library of its own, so a change to one test class reruns that test only."""

    FILES = {
        "OneTest.java": TEST_BODY % "OneTest",
        "TwoTest.java": NAMES % ("TwoTest", "OneTest"),
        "Helper.java": "package org.example;\n\npublic class Helper {\n}\n",
    }

    def test_each_test_target_runs_a_library_of_its_test_class_alone(self):
        b = generated(self.FILES)
        tests = junit_tests(b)
        one = b[tests["unit_OneTest"]["test_lib"][1:]]
        self.assertEqual(one["srcs"], ["src/test/java/org/example/OneTest.java"])
        self.assertEqual(one["deps"], [":test_lib"])
        self.assertIn("exclude", b["test_lib"]["srcs"])
        self.assertNotIn("Helper.java", b["test_lib"]["srcs"])

    def test_a_test_class_that_names_another_depends_on_its_library(self):
        b = generated(self.FILES)
        two = b[junit_tests(b)["unit_TwoTest"]["test_lib"][1:]]
        self.assertEqual(two["deps"], [":test_lib", ":test_OneTest"])

    def test_an_input_that_holds_a_test_class_source_is_refused(self):
        refusal(self, lambda m: lib(m).update(inputs=["lib/src/**"]), "holds the test class source", files=self.FILES)

    def test_two_test_classes_that_name_each_other_are_refused(self):
        files = dict(self.FILES, **{"OneTest.java": NAMES % ("OneTest", "TwoTest")})
        refusal(self, None, "names a test class that names it back", files=files)


if __name__ == "__main__":
    unittest.main()
