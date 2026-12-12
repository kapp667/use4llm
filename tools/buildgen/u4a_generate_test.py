"""Lot A of U4 (spec 3): the model keys `[release].layout`, `deps[].optional` and
`[[resolution]].licenses`, and what the generator writes from them.

A refusal is observed as in refusal_test: exit status 2, a `buildgen: refused: <key path>` line, nothing written.
The module `use-gui` is the one whose runtime classpath THIRD-PARTY.txt lists, so the fixture tree renames the
base module `alpha` to `use-gui` (directory, path and the dependency of `beta`).
"""
import shutil
import unittest

from tools.buildgen import testlib as T

APACHE = "The Apache Software License, Version 2.0"
GUI_RUNTIME = ["junit:junit:4.13.2", "org.apiguardian:apiguardian-api:1.1.2", "org.hamcrest:hamcrest-core:1.3"]
LICENSES = {
    "junit:junit:4.13.2": {"license": "Eclipse Public License 1.0", "name": "JUnit", "url": "http://junit.org"},
    "org.apiguardian:apiguardian-api:1.1.2": {"license": APACHE, "name": "apiguardian-api", "url": "https://github.com/apiguardian-team/apiguardian"},
    "org.hamcrest:hamcrest-core:1.3": {"license": "BSD 3-Clause License", "name": "Hamcrest Core", "url": "https://github.com/hamcrest/JavaHamcrest/hamcrest-core"},
}
# What Maven's license plugin printed for the same three artifacts, ordered by g:a:v (maven-THIRD-PARTY.txt of the spec).
THIRD_PARTY = (
    "\nLists of 3 third-party dependencies.\n"
    "     (Eclipse Public License 1.0) JUnit (junit:junit:4.13.2 - http://junit.org)\n"
    f"     ({APACHE}) apiguardian-api (org.apiguardian:apiguardian-api:1.1.2 - https://github.com/apiguardian-team/apiguardian)\n"
    "     (BSD 3-Clause License) Hamcrest Core (org.hamcrest:hamcrest-core:1.3 - https://github.com/hamcrest/JavaHamcrest/hamcrest-core)\n"
)


def mod(m, path):
    return next(x for x in m["module"] if x["path"] == path)


def gui_tree(with_licenses=True):
    """A base tree whose first module is `use-gui`, with the licenses of its three runtime artifacts."""
    t = T.Tree()
    shutil.move(t.path("alpha"), t.path("use-gui"))
    m = t.model()
    gui = mod(m, "alpha")
    gui["path"] = "use-gui"
    mod(m, "beta")["deps"][0]["dep"] = "//use-gui"
    gui["deps"] = [{"dep": "org.apiguardian:apiguardian-api", "scope": "compile"},
                   {"dep": "junit:junit", "scope": "compile"}]
    gui["classpath"] = {"runtime": GUI_RUNTIME, "test": GUI_RUNTIME}
    if with_licenses:
        m["resolution"][0]["licenses"] = dict(LICENSES)
    t.set_model(m)
    return t


def refuse(t, mutate, *key_paths):
    m = t.model()
    mutate(m)
    t.set_model(m)
    r = t.run()
    assert r.code == 2, f"expected exit 2, got {r.code}: {r.text}"
    lines = T.refusal_lines(r)
    assert lines, "no `buildgen: refused:` line in: " + r.text
    for kp in key_paths:
        assert any(kp in x for x in lines), f"{kp!r} not named in {lines}"
    assert t.changed_paths() == [], "a refused run must write nothing"


class Layout(unittest.TestCase):
    def layout(self, rows):
        def f(m):
            m["release"]["layout"] = rows
        return f

    def refused(self, rows, key):
        refuse(gui_tree(), self.layout(rows), key)

    def test_a_row_outside_the_zip_root_is_refused(self):
        for to in ("../outside.txt", "dir/../../outside.txt", "/abs/outside.txt"):
            with self.subTest(to=to):
                self.refused([{"from": "//:COPYING", "to": to}], "release.layout[0]")

    def test_two_rows_on_one_path_are_refused(self):
        self.refused([{"from": "//:COPYING", "to": "COPYING"}, {"from": "//:INSTALL", "to": "COPYING"}], "release.layout")

    def test_a_mode_other_than_0644_and_0755_is_refused(self):
        for mode in ("0600", "0777", "755", "0o755"):
            with self.subTest(mode=mode):
                self.refused([{"from": "//:COPYING", "to": "bin/use", "mode": mode}], "release.layout[0].mode")

    def test_a_from_that_is_not_a_label_is_refused(self):
        self.refused([{"from": "COPYING file", "to": "COPYING"}], "release.layout[0].from")

    def test_valid_rows_are_accepted_and_the_modes_are_optional(self):
        t = gui_tree()
        m = t.model()
        m["release"]["layout"] = [{"from": "//:COPYING", "to": "COPYING"},
                                  {"from": "//:use", "to": "bin/use", "mode": "0755"},
                                  {"from": "//:use.bat", "to": "bin/use.bat", "mode": "0644"}]
        t.set_model(m)
        for rel in ("COPYING", "use", "use.bat"):
            t.write(rel, "x\n")
        t.commit("root files")
        r = t.run()
        self.assertEqual(r.code, 0, r.text)

    def test_the_root_files_of_the_layout_are_exported_by_a_generated_root_build_file(self):
        t = gui_tree()
        t.write("COPYING", "licence\n")
        m = t.model()
        m["release"]["layout"] = [{"from": "//:COPYING", "to": "COPYING"}]
        t.set_model(m)
        r = t.run()
        self.assertEqual(r.code, 0, r.text)
        self.assertEqual(t.read("BUILD.bazel").splitlines()[0], T.HEADER)
        self.assertIn('"COPYING"', t.read("BUILD.bazel"))


class Optional(unittest.TestCase):
    def dep(self, **kw):
        def f(m):
            mod(m, "alpha")["deps"][0].update(kw)
        return f

    def test_a_bool_is_accepted_and_false_is_the_default(self):
        for v in (True, False):
            with self.subTest(optional=v):
                t = T.Tree()
                m = t.model()
                self.dep(optional=v)(m)
                t.set_model(m)
                self.assertEqual(t.run().code, 0)

    def test_a_non_bool_is_refused(self):
        for v in ("true", 1, ["x"]):
            with self.subTest(optional=v):
                refuse(T.Tree(), self.dep(optional=v), "module[alpha].deps[0].optional")

    def test_optional_with_scope_provided_test_or_system_is_refused(self):
        for scope in ("provided", "test", "system"):
            with self.subTest(scope=scope):
                refuse(T.Tree(), self.dep(optional=True, scope=scope), "module[alpha].deps[0]")


class ThirdParty(unittest.TestCase):
    def test_a5_the_file_lists_the_use_gui_runtime_artifacts_in_the_format_of_maven(self):
        t = gui_tree()
        r = t.run()
        self.assertEqual(r.code, 0, r.text)
        self.assertEqual(t.read("build/generated/THIRD-PARTY.txt"), THIRD_PARTY)

    def test_a_missing_license_row_is_refused(self):
        def f(m):
            del m["resolution"][0]["licenses"]["junit:junit:4.13.2"]
        refuse(gui_tree(), f, "resolution[m2_main].licenses", "junit:junit:4.13.2")

    def test_a_row_for_an_artifact_off_the_use_gui_runtime_classpath_is_refused(self):
        def f(m):
            m["resolution"][0]["artifacts"].append("org.example:extra:1.0")
            m["resolution"][0]["licenses"]["org.example:extra:1.0"] = {"license": "MIT License", "name": "extra", "url": "https://example.org"}
        refuse(gui_tree(), f, "resolution[m2_main].licenses", "org.example:extra:1.0")

    def test_a_license_name_that_a_merge_row_folds_is_refused(self):
        for alias in ("Apache-2.0", "MIT", "BSD-3-Clause", "Apache 2.0"):
            with self.subTest(alias=alias):
                def f(m, alias=alias):
                    m["resolution"][0]["licenses"]["junit:junit:4.13.2"]["license"] = alias
                refuse(gui_tree(), f, "resolution[m2_main].licenses")

    def test_a_row_without_license_name_or_url_is_refused(self):
        for key in ("license", "name", "url"):
            with self.subTest(missing=key):
                def f(m, key=key):
                    del m["resolution"][0]["licenses"]["junit:junit:4.13.2"][key]
                refuse(gui_tree(), f, "resolution[m2_main].licenses")

    def test_the_old_form_of_a_row_is_refused(self):
        def f(m):
            m["resolution"][0]["licenses"]["junit:junit:4.13.2"] = "EPL-1.0"
        refuse(gui_tree(), f, "resolution[m2_main].licenses")

    def test_a_build_without_use_gui_lists_no_dependency(self):
        t = T.Tree()
        self.assertEqual(t.run().code, 0)
        self.assertRegex(t.read("build/generated/THIRD-PARTY.txt"), r"^\nLists of 0 third-party dependencies\.\n")


if __name__ == "__main__":
    unittest.main()
