"""Claims B29 and B30 (spec 3.3): `buildgen import-pom <module> <effective-pom.xml> <classpath dir>`.

The fixture POMs hold `@ROOT@` where Maven writes the absolute checkout path; each test fills
in the scratch checkout's real path. `<classpath dir>` holds the `dependency:list` output files
`runtime.txt` and `test.txt`.
"""
import os
import tomllib
import unittest

from tools.buildgen import testlib as T

MODULE = "plugins/TlaPlugin"
SHADE = "/project/build/plugins/plugin[artifactId='maven-shade-plugin']"
ANTRUN = "/project/build/plugins/plugin[artifactId='maven-antrun-plugin']"
KEYS = ("deps", "javac", "tests", "jpms", "checkstyle")


def expected():
    with open(os.path.join(T.FIXTURES, "import-pom", "poms", "expected-tla.toml"), "rb") as f:
        return tomllib.load(f)


def bare(dep):
    return {k: v for k, v in dep.items() if v not in (None, [], "", {})}


class ImportPom(unittest.TestCase):
    def setUp(self):
        self.t = T.Tree("import-pom")

    def run_import(self, pom="tla-like"):
        src = os.path.join(T.FIXTURES, "import-pom", "poms", pom + ".xml.in")
        with open(src) as f:
            text = f.read().replace("@ROOT@", self.t.root)
        path = os.path.join(self.t.tmp, pom + ".xml")
        with open(path, "w") as f:
            f.write(text)
        return self.t.run("import-pom", MODULE, path, self.t.path("classpath"))

    def imported(self):
        return next(m for m in self.t.model()["module"] if m["path"] == MODULE)

    def test_b29_maps_the_effective_pom_onto_the_module_table(self):
        r = self.run_import()
        self.assertEqual(r.code, 0, r.text)
        got, want = self.imported(), expected()
        for key in KEYS:
            if key == "deps":
                self.assertEqual([bare(d) for d in got[key]], want[key], key)
            else:
                self.assertEqual(got[key], want[key], key)

    def test_b29_leaves_the_other_modules_alone(self):
        before = {m["path"]: m for m in self.t.model()["module"]}
        self.assertEqual(self.run_import().code, 0)
        after = {m["path"]: m for m in self.t.model()["module"]}
        for path, m in before.items():
            self.assertEqual(after[path], m, path)

    def test_b29_unmapped_plugin_is_refused_and_nothing_is_written(self):
        before = self.t.read("build/model.toml")
        r = self.run_import("shade")
        self.assertEqual(r.code, 2, r.text)
        self.assertEqual(len([x for x in r.lines if SHADE in x]), 1, r.text)
        self.assertEqual(self.t.read("build/model.toml"), before)
        self.assertEqual(self.t.changed_paths(), [])

    def test_b29_one_line_per_unmapped_xpath(self):
        r = self.run_import("two-unmapped")
        self.assertEqual(r.code, 2, r.text)
        for xpath in (SHADE, ANTRUN):
            self.assertEqual(len([x for x in r.lines if xpath in x]), 1, (xpath, r.text))

    def test_b30_no_written_line_holds_the_checkout_path(self):
        self.assertEqual(self.run_import().code, 0)
        text = self.t.read("build/model.toml")
        self.assertNotIn(self.t.root, text)
        self.assertNotIn(self.t.tmp, text)
        self.assertEqual(self.imported()["tests"]["it"]["sysprops"]["repo"], "@runfiles")


if __name__ == "__main__":
    unittest.main()
