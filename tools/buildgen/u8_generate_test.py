"""U8 (spec 3, R5 to R8): `buildgen check` refuses a build file that names the archived repository, and only a
build file of the scope.

`check` reads `git archive HEAD`, so each tree is committed before the run. Each refusal is paired with a tree
that holds the same string outside the scope (R7) or a bare `use4llm-plugins` (R8), so a check that refuses
every file, or every mention of the word, fails these tests. The expected lines are written from the claim.
"""
import unittest

from tools.buildgen import testlib as T

NAMED = "kapp667/use4llm-plugins"
LINE = f"x {NAMED}\n"
# One file of each class of the scope (R5), then the other classes the scope lists.
SCOPE = [".github/workflows/pr.yml", "ci/BUILD.bazel", "use-assembly/BUILD.bazel", "build/model.toml",
         "build/rules/policy.bzl", ".bazelrc"]
SCOPE_MORE = ["pom.xml", "MODULE.bazel.lock", ".bazelversion", "build/m2_x_install.json", "WORKSPACE.bzlmod", "x/BUILD"]
OUTSIDE = ["plugins/docs/x.md", ".claude/hooks/x.py", "prototypes/x.txt"]


def fresh():
    t = T.Tree()
    t.generate()
    return t


def plant(t, path, text=LINE):
    """Appends `text` to `path` (creating it) and returns the 1-based number of its first line."""
    before = t.read(path) if path in t.files() else ""
    t.write(path, before + text)
    return before.count("\n") + 1


def archived(r):
    return [x for x in T.finding_lines(r) if "archived-repo" in x]


def want(path, n):
    return f"buildgen check: archived-repo: {path}: line {n} names {NAMED}"


class ArchivedRepo(unittest.TestCase):
    def test_r5_each_class_of_the_scope_names_the_file_and_the_line(self):
        t = fresh()
        lines = {}
        for path in SCOPE + SCOPE_MORE:
            lines[path] = plant(t, path, "# " + LINE if path == "build/model.toml" else LINE)
        t.commit()
        r = t.run("check")
        self.assertEqual(r.code, 1, r.text)
        self.assertEqual(sorted(archived(r)), sorted(want(p, n) for p, n in lines.items()), r.text)

    def test_r6_a_file_that_names_it_on_two_lines_gets_two_findings(self):
        t = fresh()
        plant(t, "ci/notes.txt", f"a\nb {NAMED}\nc\nd {NAMED}\n")
        t.commit()
        r = t.run("check")
        self.assertEqual(r.code, 1, r.text)
        self.assertEqual(sorted(archived(r)), [want("ci/notes.txt", 2), want("ci/notes.txt", 4)], r.text)

    def test_r7_the_same_string_outside_the_scope_is_not_refused(self):
        t = fresh()
        plant(t, "ci/notes.txt")  # the control: a scope file is refused in this same tree
        for path in OUTSIDE:
            plant(t, path)
        t.commit()
        r = t.run("check")
        self.assertEqual(archived(r), [want("ci/notes.txt", 1)], r.text)

    def test_r8_the_bare_word_of_a_history_comment_is_not_refused(self):
        t = fresh()
        plant(t, "ci/notes.txt")  # the control: the owner-qualified name is refused in this same tree
        for path in ("ci/check-role-split.sh", "ci/verification-sync.sh", "use-assembly/check-plugins.sh"):
            plant(t, path, "# the history of use4llm-plugins is kept in the docs\n")
        t.commit()
        r = t.run("check")
        self.assertEqual(archived(r), [want("ci/notes.txt", 1)], r.text)

    def test_r3_a_clean_tree_has_no_archived_finding(self):
        r = fresh().run("check")
        self.assertEqual((r.code, archived(r)), (0, []), r.text)


if __name__ == "__main__":
    unittest.main()
