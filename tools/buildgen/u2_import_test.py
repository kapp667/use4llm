"""Claims A1 to A3 and A16 (spec 3.1, 3.2): `import-pom` reads the compiler configuration of the
execution `default-compile`, as the effective POM of Maven writes it, and never drops a flag in
silence.

The fixture POMs hold `@ROOT@` where Maven writes the absolute checkout path. `tla-exec` is the
effective POM of plugins/TlaPlugin at the Maven base: Error Prone and lint sit in the execution
`default-compile`, `<proc>none</proc>` in `default-testCompile`.
"""
import os
import tomllib
import unittest

from tools.buildgen import testlib as T

MODULE = "plugins/TlaPlugin"
COMPILER = "/project/build/plugins/plugin[artifactId='maven-compiler-plugin']"
JAVAC_KEYS = ("errorprone", "ep_flags", "ep_path", "lint_werror", "processors", "proc_none")


def expected_javac():
    with open(os.path.join(T.FIXTURES, "import-pom", "poms", "expected-tla.toml"), "rb") as f:
        return tomllib.load(f)["javac"]


class ImportExecution(unittest.TestCase):
    def setUp(self):
        self.t = T.Tree("import-pom")

    def run_import(self, pom):
        src = os.path.join(T.FIXTURES, "import-pom", "poms", pom + ".xml.in")
        with open(src) as f:
            text = f.read().replace("@ROOT@", self.t.root)
        path = os.path.join(self.t.tmp, pom + ".xml")
        with open(path, "w") as f:
            f.write(text)
        return self.t.run("import-pom", MODULE, path, self.t.path("classpath"))

    def imported(self):
        return next(m for m in self.t.model()["module"] if m["path"] == MODULE)

    def refused_untouched(self, r, *needles):
        self.assertEqual(r.code, 2, r.text)
        for n in needles:
            self.assertTrue(any(n in x for x in r.lines), f"{n!r} not named in: {r.text}")
        self.assertEqual(self.t.changed_paths(), [], "a refused import writes nothing")

    # A1
    def test_a1_reads_error_prone_and_lint_from_the_default_compile_execution(self):
        r = self.run_import("tla-exec")
        self.assertEqual(r.code, 0, r.text)
        got = self.imported()["javac"]
        want = expected_javac()
        for key in JAVAC_KEYS:
            self.assertEqual(got[key], want[key], key)

    def test_a1_other_modules_keep_error_prone_and_lint_off(self):
        self.assertEqual(self.run_import("tla-exec").code, 0)
        for m in self.t.model()["module"]:
            if m["path"] == MODULE:
                continue
            self.assertFalse(m["javac"]["errorprone"], m["path"])
            self.assertFalse(m["javac"]["lint_werror"], m["path"])

    def test_a1_the_checkstyle_config_location_of_an_execution_is_read(self):
        self.assertEqual(self.run_import("tla-exec").code, 0)
        self.assertEqual(self.imported()["checkstyle"], "checkstyle.xml")

    def test_a1_the_test_compile_execution_never_reaches_the_main_library(self):
        r = self.run_import("exec-test-only-ep")
        self.assertEqual(r.code, 0, r.text)
        jv = self.imported()["javac"]
        self.assertFalse(jv["errorprone"])
        self.assertEqual(jv["ep_flags"], [])
        self.assertEqual(jv["ep_path"], [])
        self.assertTrue(jv["lint_werror"], "the lint flags of default-compile are kept")

    # A2
    def test_a2_an_unmapped_argument_of_the_execution_is_refused_naming_the_execution(self):
        r = self.run_import("exec-unmapped-token")
        self.refused_untouched(r, "default-compile", "-Xmaxerrs")

    # A3
    def test_a3_werror_without_lint_is_an_import_problem(self):
        r = self.run_import("exec-werror-only")
        self.refused_untouched(r, "-Werror")

    def test_a3_lint_without_werror_is_an_import_problem(self):
        r = self.run_import("exec-lint-only")
        self.refused_untouched(r, "-Xlint:all")


if __name__ == "__main__":
    unittest.main()
