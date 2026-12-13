"""Lot A of U7 (spec 3, A3 to A5 and A7 to A14): the `[upstream_pom]` table of the model and
`import-pom <pom path> <blob>`, which maps an upstream change of a deleted pom.xml onto the model.

A refusal is observed as: exit status 2, the line the spec gives, nothing written. A successful import is observed
as: exit 0, the model rows that changed (and no other line), and a second generator run that writes nothing more.
"""
import subprocess
import unittest

from tools.buildgen import testlib as T

POM = "alpha/pom.xml"
BLOB0 = "0" * 40
BARE_LICENSES = ('licenses = { "org.hamcrest:hamcrest-core:1.3" = { license = "The BSD License", name = "Hamcrest Core", '
                 'url = "https://example.org/hamcrest" } }')


def pom(apiguardian_extra="", comment="a comment", apiguardian_version="1.1.2", junit=True, plugin_version="1.0"):
    """A small upstream POM. Every argument is one thing an upstream commit may change."""
    junit_dep = ("<dependency><groupId>junit</groupId><artifactId>junit</artifactId><version>4.13.2</version>"
                 "<scope>test</scope></dependency>") if junit else ""
    return f"""<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>org.example</groupId><artifactId>alpha</artifactId><version>1.0.0</version>
  <!-- {comment} -->
  <dependencies>
    <dependency><groupId>org.apiguardian</groupId><artifactId>apiguardian-api</artifactId>
      <version>{apiguardian_version}</version>{apiguardian_extra}</dependency>
    {junit_dep}
  </dependencies>
  <build><plugins>
    <plugin><artifactId>maven-jar-plugin</artifactId><version>3.4.1</version></plugin>
    <plugin><artifactId>maven-surefire-plugin</artifactId><version>{plugin_version}</version></plugin>
  </plugins></build>
</project>
"""


def blob(t, text):
    p = subprocess.run(["git", "hash-object", "-w", "--stdin"], cwd=t.root, input=text, capture_output=True,
                       text=True, check=True, env={**T.GIT_ENV, "PATH": "/usr/bin:/bin"})
    return p.stdout.strip()


def tree(old_text, table=None):
    """A generated fixture tree whose table row for alpha/pom.xml is the blob of `old_text`."""
    t = T.Tree()
    m = t.model()
    m["upstream_pom"] = table if table is not None else {POM: blob(t, old_text)}
    t.set_model(m, commit=False)
    # The real model writes the keys of inline tables bare (`license = ...`): an import must keep those lines as they are.
    t.write("build/model.toml", t.read("build/model.toml").replace("licenses = {}", BARE_LICENSES, 1))
    t.commit("model")
    t.generate()
    return t


def refused(test, t, *texts):
    r = t.run()
    test.assertEqual(r.code, 2, r.text)
    lines = "\n".join(T.refusal_lines(r))
    for text in texts:
        test.assertIn(text, lines)
    test.assertEqual(t.changed_paths(), [], "a refused run must write nothing")


def changed_lines(t):
    """(removed, added) lines of build/model.toml against HEAD."""
    out = T.git(t.root, "diff", "-U0", "--", "build/model.toml").splitlines()
    return ([x[1:] for x in out if x.startswith("-") and not x.startswith("---")],
            [x[1:] for x in out if x.startswith("+") and not x.startswith("+++")])


class Table(unittest.TestCase):
    def with_table(self, table):
        t = T.Tree()
        m = t.model()
        m["upstream_pom"] = table
        t.set_model(m)
        return t

    def test_a3_a_value_that_is_no_blob_sha_is_refused(self):
        for bad in ("x", "A" * 40, "a" * 39, ""):
            with self.subTest(bad=bad):
                refused(self, self.with_table({"pom.xml": bad}), "upstream_pom[pom.xml]: expected a git blob sha")

    def test_a4_a_key_that_is_no_pom_path_is_refused(self):
        for bad in ("src/Foo.java", "Pom.xml", "a/B/pom.xml", "pom.xml.bak"):
            with self.subTest(bad=bad):
                refused(self, self.with_table({bad: BLOB0}),
                        f"upstream_pom[{bad}]: expected the path of an upstream pom.xml")

    def test_the_table_is_required(self):
        t = T.Tree()
        m = t.model()
        del m["upstream_pom"]
        t.set_model(m)
        r = t.run()
        self.assertEqual(r.code, 2, r.text)
        self.assertIn("buildgen: refused: upstream_pom: missing key", T.refusal_lines(r))
        self.assertEqual(t.changed_paths(), [])

    def test_a5_a_module_key_upstream_pom_is_refused(self):
        t = T.Tree()
        m = t.model()
        m["module"][0]["upstream_pom"] = ""
        t.set_model(m)
        refused(self, t, "module[alpha].upstream_pom: unknown key")

    def test_a_table_of_path_rows_generates_and_checks(self):
        t = self.with_table({"pom.xml": BLOB0, "use-assembly/pom.xml": "f" * 40, "alpha/pom.xml": "1" * 40})
        t.generate()
        r = t.run("check")
        self.assertEqual((r.code, r.text), (0, ""))


class ImportUpstreamPom(unittest.TestCase):
    def imported(self, old, new, **kw):
        t = tree(old)
        b = blob(t, new)
        return t, b, t.run("import-pom", POM, b)

    def settled(self, t):
        """After an import the generated files already match the model: a run writes nothing more, check passes."""
        before = t.files()
        self.assertEqual(t.run().code, 0)
        self.assertEqual(t.files(), before)
        r = t.run("check")
        self.assertEqual((r.code, r.text), (0, ""))

    def test_a7_a_changed_optional_flag_reaches_the_dep_and_the_row(self):
        t, b, r = self.imported(pom(), pom(apiguardian_extra="<optional>true</optional>"))
        self.assertEqual(r.code, 0, r.text)
        m = t.model()
        dep = next(d for d in next(x for x in m["module"] if x["path"] == "alpha")["deps"]
                   if d["dep"] == "org.apiguardian:apiguardian-api")
        self.assertEqual(dep, {"dep": "org.apiguardian:apiguardian-api", "scope": "compile", "optional": True})
        self.assertEqual(m["upstream_pom"][POM], b)
        self.settled(t)

    def test_a7_a_changed_scope_reaches_the_dep(self):
        t, b, r = self.imported(pom(), pom(apiguardian_extra="<scope>provided</scope>"))
        self.assertEqual(r.code, 0, r.text)
        dep = next(d for d in next(x for x in t.model()["module"] if x["path"] == "alpha")["deps"]
                   if d["dep"] == "org.apiguardian:apiguardian-api")
        self.assertEqual(dep["scope"], "provided")

    def test_a8_only_the_dep_line_and_the_row_change(self):
        t, b, r = self.imported(pom(), pom(apiguardian_extra="<optional>true</optional>"))
        self.assertEqual(r.code, 0, r.text)
        removed, added = changed_lines(t)
        self.assertEqual(len(removed), 2, removed)
        self.assertEqual(len(added), 2, added)
        self.assertTrue(any(x.startswith("deps = ") and '"optional" = true' in x for x in added), added)
        self.assertIn(f'"{POM}" = "{b}"', added)
        self.assertIn(BARE_LICENSES, t.read("build/model.toml").splitlines())

    def test_a9_a_dep_the_model_already_lists_changes_only_the_row(self):
        t, b, r = self.imported(pom(junit=False), pom(junit=True))
        self.assertEqual(r.code, 0, r.text)
        removed, added = changed_lines(t)
        self.assertEqual((len(removed), len(added)), (1, 1), (removed, added))
        self.assertEqual(added, [f'"{POM}" = "{b}"'])

    def test_a10_comments_and_whitespace_change_only_the_row(self):
        t, b, r = self.imported(pom(), pom(comment="another comment").replace("  <dependencies>", "\n\n      <dependencies>"))
        self.assertEqual(r.code, 0, r.text)
        removed, added = changed_lines(t)
        self.assertEqual(added, [f'"{POM}" = "{b}"'])
        self.assertEqual(len(removed), 1)

    def test_a11_each_unmapped_change_is_one_refusal_line_naming_its_xpath(self):
        t = tree(pom())
        before = t.read("build/model.toml")
        r = t.run("import-pom", POM, blob(t, pom(junit=False, plugin_version="2.0")))
        self.assertEqual(r.code, 2, r.text)
        self.assertEqual(sorted(r.lines), sorted([
            f"buildgen: refused: {POM} /project/build[1]/plugins[1]/plugin[2]/version[1]: outside the closed mapping list",
            f"buildgen: refused: {POM} /project/dependencies/dependency[junit:junit]: removed: edit the model by hand",
        ]))
        self.assertEqual(t.read("build/model.toml"), before)
        self.assertEqual(t.changed_paths(), [])

    def test_a12_a_version_change_is_refused_for_a_hand_edit_of_the_model_and_its_pin(self):
        t = tree(pom())
        before = t.read("build/model.toml")
        r = t.run("import-pom", POM, blob(t, pom(apiguardian_version="1.1.3")))
        self.assertEqual(r.code, 2, r.text)
        self.assertEqual(r.lines, [f"buildgen: refused: {POM} /project/dependencies/dependency[org.apiguardian:apiguardian-api]: "
                                   "version or exclusions changed: edit the model and its pin by hand"])
        self.assertEqual(t.read("build/model.toml"), before)

    def test_a13_a_pom_without_a_row_is_refused(self):
        t = tree(pom())
        r = t.run("import-pom", "x/pom.xml", blob(t, pom()))
        self.assertEqual(r.code, 2, r.text)
        self.assertIn("upstream_pom[x/pom.xml]: no row: the model does not track this upstream POM", r.text)
        self.assertEqual(t.changed_paths(), [])

    def test_a14_a_blob_that_is_not_in_the_repository_is_refused(self):
        t = tree(pom())
        r = t.run("import-pom", POM, BLOB0)
        self.assertEqual(r.code, 2, r.text)
        self.assertIn(f"{BLOB0} is no blob of this repository", r.text)
        self.assertEqual(t.changed_paths(), [])


if __name__ == "__main__":
    unittest.main()
