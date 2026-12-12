"""Claims B16 and B20 to B28 (spec 3.3): `buildgen check` on committed fixture trees.

`check` reads `git archive HEAD`, so every fault is committed before the run. Each planted
fault is paired with a clean run of the same tree (B20) so that a check that refuses
everything fails these tests.
"""
import unittest

from tools.buildgen import testlib as T


def fresh():
    t = T.Tree()
    t.generate()
    return t


class Check(unittest.TestCase):
    def only_finding(self, t, rule, path):
        r = t.run("check")
        self.assertEqual(r.code, 1, r.text)
        found = T.finding_lines(r)
        self.assertEqual(len(found), 1, r.text)
        self.assertRegex(found[0], T.finding(rule, path))
        return r

    def test_b20_committed_fixture_is_clean(self):
        r = fresh().run("check")
        self.assertEqual((r.code, r.text), (0, ""))

    def test_b21_generated_build_file_edited_by_hand(self):
        t = fresh()
        t.write("alpha/BUILD.bazel", t.read("alpha/BUILD.bazel") + "# edited by hand\n")
        t.commit()
        self.only_finding(t, "stale", "alpha/BUILD.bazel")

    def test_b21_stale_after_a_model_change_without_regeneration(self):
        t = fresh()
        m = t.model()
        m["java"]["errorprone"] = "2.40.0"
        t.set_model(m)
        r = t.run("check")
        self.assertEqual(r.code, 1, r.text)
        self.assertTrue(any(x.startswith("buildgen check: stale: ") for x in T.finding_lines(r)), r.text)

    def test_b22_maven_files(self):
        for path in ("pom.xml", "mvnw", "mvnw.cmd", ".mvn/jvm.config"):
            with self.subTest(path=path):
                t = fresh()
                t.write(path, "x\n")
                t.commit()
                self.only_finding(t, "maven-file", path)

    def test_gazelle_file(self):
        t = fresh()
        t.write("tools/gazelle.yaml", "x: 1\n")
        t.commit()
        self.only_finding(t, "gazelle-file", "tools/gazelle.yaml")

    def test_b23_hand_written_build_file_in_a_new_package(self):
        t = fresh()
        t.write("newpkg/BUILD.bazel", 'java_library(name = "x", srcs = ["X.java"])\n')
        t.commit()
        self.only_finding(t, "unowned-build-file", "newpkg/BUILD.bazel")

    def test_b23_other_build_file_kinds(self):
        for path in ("newpkg/rules.bzl", "WORKSPACE", "newpkg/BUILD", "build/extra_install.json"):
            with self.subTest(path=path):
                t = fresh()
                t.write(path, "x\n")
                t.commit()
                self.only_finding(t, "unowned-build-file", path)

    def test_b23_closed_list_files_are_accepted(self):
        t = fresh()
        for path in ("build/rules/antlr.bzl", "build/java/BUILD.bazel", "build/probe/BUILD.bazel", ".bazelrc",
                     "tools/buildgen/BUILD.bazel", "MODULE.bazel.lock", "build/m2_main_install.json"):
            t.write(path, "# hand written, on closed list 4\n")
        t.commit()
        r = t.run("check")
        self.assertEqual((r.code, r.text), (0, ""))

    def test_b24_script_with_no_target(self):
        for path in ("ci/foo.sh", "ci/foo.py", "ci/Foo.java"):
            with self.subTest(path=path):
                t = fresh()
                t.write(path, "x\n")
                t.commit()
                self.only_finding(t, "uncovered-source", path)

    def test_b24_uncovered_row_and_fixture_path_are_accepted(self):
        t = T.Tree()
        t.write("ci/foo.sh", "x\n")
        t.write("tools/buildgen/fixtures/some/Fixture.java", "class Fixture {}\n")
        t.commit()
        m = t.model()
        m["uncovered"] = [{"glob": "ci/*.sh", "reason": "skill-script", "until": "U6"}]
        t.set_model(m)
        t.generate()
        r = t.run("check")
        self.assertEqual((r.code, r.text), (0, ""))

    def test_b25_test_class_outside_sources_test(self):
        t = fresh()
        t.write("alpha/src/test/java/FooTest.java", "class FooTest {}\n")
        t.commit()
        self.only_finding(t, "uncovered-source", "alpha/src/test/java/FooTest.java")

    def test_b25_test_class_inside_sources_test_is_owned(self):
        t = fresh()
        t.write("alpha/src/test/java/org/example/BarTest.java", "import org.junit.Test;\nclass BarTest {\n    @Test\n    public void t() {}\n}\n")
        t.commit()
        # Owned, so never `uncovered-source`. The module's BUILD.bazel holds one `unit_<Class>`
        # target per test class, so it is stale until the generator runs again.
        self.only_finding(t, "stale", "alpha/BUILD.bazel")
        t.generate()
        r = t.run("check")
        self.assertEqual((r.code, r.text), (0, ""))

    def test_b26_foreign_header(self):
        t = fresh()
        t.write("notes/copy.txt", T.HEADER + "\nbody\n")
        t.commit()
        self.only_finding(t, "foreign-header", "notes/copy.txt")

    def test_b16_uncovered_glob_matching_no_tracked_file(self):
        t = fresh()
        m = t.model()
        m["uncovered"] = [{"glob": "nothing/**/*.sh", "reason": "skill-script", "until": "U6"}]
        t.set_model(m)
        self.only_finding(t, "stale-uncovered", "nothing/**/*.sh")

    def test_b16_uncovered_glob_matching_an_owned_source(self):
        t = fresh()
        m = t.model()
        m["uncovered"] = [{"glob": "alpha/src/main/java/**/*.java", "reason": "not-in-reactor", "until": "U6"}]
        t.set_model(m)
        self.only_finding(t, "stale-uncovered", "alpha/src/main/java/**/*.java")

    def test_b27_untracked_file_does_not_change_check(self):
        t = fresh()
        t.write("scratch/BUILD.bazel", "# untracked\n")
        r = t.run("check")
        self.assertEqual((r.code, r.text), (0, ""))
        t.commit()
        self.only_finding(t, "unowned-build-file", "scratch/BUILD.bazel")

    def test_b28_check_leaves_the_work_tree_unchanged(self):
        t = fresh()
        t.write("ci/foo.sh", "x\n")
        t.commit("planted")
        t.write("alpha/src/main/java/org/example/Alpha.java", "class Alpha {} // uncommitted edit\n")
        t.write("scratch/untracked.txt", "y\n")
        before_status, before_files = T.porcelain(t.root), t.files()
        r = t.run("check")
        self.assertEqual(r.code, 1, r.text)
        self.assertEqual(T.porcelain(t.root), before_status)
        self.assertEqual(t.files(), before_files)


if __name__ == "__main__":
    unittest.main()
