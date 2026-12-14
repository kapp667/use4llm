"""Unit SD (kapp667/use4llm#196): a dependency of build/model.toml may carry `classifiers = [..]`.

Some coordinates are pom-only. The javafx coordinates are the case: the classes sit in the `linux` classifier jar,
so strict Java deps asks for `@m2_gui//:org_openjfx_javafx_graphics_linux`, and `g:a` alone cannot name it.
The generator emits the coordinate's own label and, next to it, `<label>_<classifier>` for each classifier
(rules_jvm_external naming). A dependency without the key gets the coordinate's label only.
The generated BUILD file is read as data: each Starlark call parses as a Python call.
"""
import ast
import unittest

from tools.buildgen import testlib as T

FIXTURE = "golden/errorprone"
DEP = "org.apiguardian:apiguardian-api"
LABEL = "@m2_ep//:org_apiguardian_apiguardian_api"


def deps_of(text, name):
    """The `deps` literal of the rule called `name` in a generated BUILD file."""
    for node in ast.parse(text).body:
        if not (isinstance(node, ast.Expr) and isinstance(node.value, ast.Call)):
            continue
        kw = {k.arg: k.value for k in node.value.keywords}
        if "name" in kw and ast.literal_eval(kw["name"]) == name:
            return ast.literal_eval(kw["deps"])
    raise AssertionError(f"no rule {name} with deps")


def compile_deps(classifiers):
    """Generates the fixture with `classifiers` on the compile dependency of module `plug`, or without the key."""
    t = T.Tree(FIXTURE, subdir="input")
    m = t.model()
    dep = next(x for x in m["module"] if x["path"] == "plug")["deps"][0]
    assert dep["dep"] == DEP and dep["scope"] == "compile", dep
    if classifiers is not None:
        dep["classifiers"] = classifiers
    t.set_model(m)
    r = t.run()
    return r, (deps_of(t.read("plug/BUILD.bazel"), "plug") if r.code == 0 else [])


class Classifiers(unittest.TestCase):
    def test_a_dependency_without_the_key_gets_the_coordinate_label_only(self):
        r, deps = compile_deps(None)
        self.assertEqual(r.code, 0, r.text)
        self.assertEqual([d for d in deps if d.startswith(LABEL)], [LABEL], deps)

    def test_a_linux_classifier_gives_the_coordinate_label_and_the_linux_label(self):
        r, deps = compile_deps(["linux"])
        self.assertEqual(r.code, 0, r.text)
        self.assertEqual(sorted(d for d in deps if d.startswith(LABEL)), [LABEL, LABEL + "_linux"], deps)

    def test_each_classifier_of_the_list_gets_its_label(self):
        r, deps = compile_deps(["linux", "win"])
        self.assertEqual(r.code, 0, r.text)
        self.assertEqual(sorted(d for d in deps if d.startswith(LABEL)),
                         [LABEL, LABEL + "_linux", LABEL + "_win"], deps)


if __name__ == "__main__":
    unittest.main()
