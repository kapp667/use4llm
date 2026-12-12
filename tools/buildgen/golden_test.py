"""Claims B31 and B32 (spec 3.3): the golden fixtures, one per module kind, and the usage line.

`golden/<kind>/input` is a model with its sources, `golden/<kind>/expected/<path>.golden` is
the generator's output for it without the GENERATED header line (see testlib.golden_diff).
"""
import re
import unittest

from tools.buildgen import testlib as T


def target(text, name):
    return re.search(r'name\s*=\s*"' + re.escape(name) + '"', text) is not None


class Golden(unittest.TestCase):
    def test_b31_library(self):
        self.assertEqual(T.golden_diff("library"), [])

    def test_b31_system_jars(self):
        self.assertEqual(T.golden_diff("system-jars"), [])

    def test_b31_checks(self):
        self.assertEqual(T.golden_diff("checks"), [])

    def test_b31_an_edited_expected_file_fails_naming_that_file(self):
        fixtures = T.edited_fixtures("library", "lib/BUILD.bazel", "# edited by hand\n")
        self.assertEqual(T.golden_diff("library", fixtures=fixtures), ["lib/BUILD.bazel: differs from expected"])


class Targets(unittest.TestCase):
    """The target layout of shape section 3, read off the generated files of each module kind."""

    def generated(self, kind, path):
        t = T.Tree("golden/" + kind, subdir="input")
        t.generate(commit=False)
        return t.read(path)

    def test_library_module(self):
        b = self.generated("library", "lib/BUILD.bazel")
        for name in ("lib", "provided", "policy", "test_lib", "unit_LibTest", "unit"):
            self.assertTrue(target(b, name), name)
        self.assertIn("module_policy", b)
        self.assertIn("gate-pr", b)
        self.assertFalse(target(b, "lib_plugin"), "no bundle_lib, so no plugin jar")

    def test_system_jar_module_bundles_its_jars(self):
        b = self.generated("system-jars", "plugins/ModelValidator/BUILD.bazel")
        self.assertTrue(target(b, "ModelValidator_plugin"))
        self.assertIn("java_single_jar(", b)
        self.assertIn("//plugins/ModelValidator/trunk/lib:kodkod", b)
        self.assertTrue(target(b, "unit_MvTest"))

    def test_checks_module_has_no_main_library(self):
        b = self.generated("checks", "checks/BUILD.bazel")
        self.assertTrue(target(b, "test_lib"))
        self.assertTrue(target(b, "unit_ChecksTest"))
        self.assertFalse(target(b, "checks"), "no main sources, so no //checks:checks")


class Usage(unittest.TestCase):
    def test_b32_unknown_subcommand(self):
        r = T.Tree().run("chek")
        self.assertEqual(r.code, 2, r.text)
        self.assertTrue(any("usage:" in x for x in r.lines), r.text)


if __name__ == "__main__":
    unittest.main()
