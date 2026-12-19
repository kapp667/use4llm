"""Claims A4 to A6, A11 and A16 (spec 3.1, 3.2) and B7 (spec 3.3): the model keys of Error Prone,
lint and `proc_none`, and what the generator writes for them.

A refusal is observed as in refusal_test: exit status 2, a `buildgen: refused:` line that names
the key path, nothing written. A generated BUILD file is read as data: every Starlark call parses
as a Python call, so a rule is a name and its keyword arguments.
"""
import ast
import json
import unittest

from tools.buildgen import testlib as T

FIXTURE = "golden/errorprone"
EP = "com.google.errorprone:error_prone_core"
DATAFLOW = "io.github.eisop:dataflow-errorprone"
FLAGS = ["-XepOpt:CheckReturnValue:Packages=org.example", "-Xep:CheckReturnValue:ERROR", "-Xep:UnusedVariable:ERROR"]
# A5: lint, the two compile-policy options, then the plugin and its flags as ONE quoted element.
PLUGIN_ARG = "-Xplugin:ErrorProne " + " ".join(FLAGS)
JAVACOPTS = ["-Xlint:all", "-Werror", "-XDcompilePolicy=simple", "--should-stop=ifError=FLOW", "'" + PLUGIN_ARG + "'"]


def mod(m, path):
    return next(x for x in m["module"] if x["path"] == path)


def rules(text):
    """{name: {keyword: literal or None}} of every call in a generated BUILD file that has a name."""
    out = {}
    for node in ast.parse(text).body:
        if not (isinstance(node, ast.Expr) and isinstance(node.value, ast.Call)):
            continue
        kw = {k.arg: k.value for k in node.value.keywords}
        if "name" not in kw:
            continue
        vals = {}
        for k, v in kw.items():
            try:
                vals[k] = ast.literal_eval(v)
            except ValueError:
                vals[k] = None
        out[vals["name"]] = vals
    return out


def generated(mutate=None):
    t = T.Tree(FIXTURE, subdir="input")
    if mutate:
        m = t.model()
        mutate(m, t)
        t.set_model(m)
    t.generate(commit=False)
    return t


class Refusals(unittest.TestCase):
    def baseline_generates(self):
        """The control of every refusal below: the unmutated fixture is a valid model."""
        r = T.Tree(FIXTURE, subdir="input").run()
        self.assertEqual(r.code, 0, "the unmutated fixture must generate: " + r.text)

    def refuse(self, mutate, *needles):
        self.baseline_generates()
        t = T.Tree(FIXTURE, subdir="input")
        m = t.model()
        mutate(m, t)
        t.set_model(m)
        r = t.run()
        self.assertEqual(r.code, 2, r.text)
        lines = T.refusal_lines(r)
        self.assertTrue(lines, "no `buildgen: refused:` line in: " + r.text)
        for n in needles:
            self.assertTrue(any(n in x for x in lines), f"{n!r} not named in {lines}")
        self.assertEqual(t.changed_paths(), [], "a refused run must write nothing")

    def test_a4_error_prone_on_with_an_empty_ep_path(self):
        self.refuse(lambda m, t: mod(m, "plug")["javac"].update(ep_path=[]), "plug", "javac.ep_path")

    def test_a4_ep_path_without_error_prone_core(self):
        self.refuse(lambda m, t: mod(m, "plug")["javac"].update(ep_path=[DATAFLOW]), "plug", "javac.ep_path")

    def test_a4_ep_flags_while_error_prone_is_off(self):
        self.refuse(lambda m, t: mod(m, "mv")["javac"].update(ep_flags=["-Xep:X:ERROR"]), "mv", "javac.ep_flags")

    def test_a4_ep_path_names_a_coordinate_outside_the_resolution(self):
        self.refuse(lambda m, t: mod(m, "plug")["javac"].update(ep_path=[EP, "org.nosuch:thing"]), "plug", "javac.ep_path")

    def test_a4_error_prone_core_resolved_at_another_version(self):
        def f(m, t):
            arts = m["resolution"][0]["artifacts"]
            arts[arts.index(EP + ":2.41.0")] = EP + ":2.40.0"
        self.refuse(f, "javac.ep_path")

    def test_a16_proc_none_with_processors(self):
        def f(m, t):
            mod(m, "mv")["javac"].update(processors=["org.apiguardian:apiguardian-api"])
        self.refuse(f, "mv", "javac.proc_none")

    def test_b7_a_module_descriptor_in_a_module_without_jpms(self):
        self.baseline_generates()
        t = T.Tree(FIXTURE, subdir="input")
        t.write("plug/src/main/java/module-info.java", "module org.example.plug {}\n")
        t.commit("descriptor")
        r = t.run()
        self.assertEqual(r.code, 2, r.text)
        self.assertIn("module-info.java", r.text)
        self.assertEqual(t.changed_paths(), [], "a refused run must write nothing")


class Generated(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.t = generated()
        cls.plug = rules(cls.t.read("plug/BUILD.bazel"))
        cls.mv = rules(cls.t.read("mv/BUILD.bazel"))

    def test_a5_the_main_library_carries_the_plugin_and_the_ordered_javacopts(self):
        lib = self.plug["plug"]
        self.assertEqual(lib["plugins"], ["//build/java:errorprone"])
        self.assertEqual(lib["javacopts"], JAVACOPTS)

    def test_a6_the_plugin_argument_is_one_quoted_element(self):
        """Unquoted, javacopts are Bourne-tokenized, the -Xep options become separate options that
        VanillaJavaBuilder drops, and the planted source compiles (spec A6, measured)."""
        copts = self.plug["plug"]["javacopts"]
        ep = [o for o in copts if "-Xplugin:ErrorProne" in o]
        self.assertEqual(len(ep), 1)
        self.assertTrue(ep[0].startswith("'") and ep[0].endswith("'"), ep[0])
        self.assertEqual([o for o in copts if o.lstrip("'").startswith("-Xep")], [])

    def test_a5_the_test_library_has_neither_error_prone_nor_lint(self):
        test_lib = self.plug["test_lib"]
        self.assertFalse(test_lib.get("plugins"), test_lib)
        self.assertEqual([o for o in (test_lib.get("javacopts") or []) if "Xplugin" in o or o == "-Werror" or "Xlint" in o], [])

    def test_a5_no_other_library_has_either(self):
        for name, r in self.mv.items():
            self.assertNotIn("//build/java:errorprone", r.get("plugins") or [], name)
            for o in r.get("javacopts") or []:
                self.assertNotIn("Xplugin:ErrorProne", o, name)
                self.assertNotEqual(o, "-Werror", name)

    def test_a16_proc_none_becomes_a_javac_option(self):
        self.assertEqual(self.mv["mv"]["javacopts"], ["-proc:none"])

    def test_a11_expected_json_records_the_flags_the_build_must_carry(self):
        got = json.loads(self.t.read("build/generated/expected.json"))["modules"]["plug"]
        self.assertTrue(got["errorprone"])
        self.assertEqual(got["errorprone_version"], "2.41.0")
        # Bourne-tokenized form of the five options: the plugin argument stays one string
        self.assertEqual(got["javacopts"], JAVACOPTS[:4] + [PLUGIN_ARG])
        self.assertEqual(got["ep_path"], [EP + ":2.41.0", DATAFLOW + ":3.41.0-eisop1"])

    def test_a11_a_module_without_error_prone_says_so(self):
        got = json.loads(self.t.read("build/generated/expected.json"))["modules"]["mv"]
        self.assertFalse(got["errorprone"])
        self.assertIsNone(got["errorprone_version"])


class MovedToEpOff(unittest.TestCase):
    def test_a15_a_module_moved_to_error_prone_off_shows_in_expected_json_and_in_the_build(self):
        """The `ep_off` fault of the plan: the model says errorprone = false, so the generated
        files drop the plugin, and expected.json (which gate_test reads) says so."""
        def f(m, t):
            jv = mod(m, "plug")["javac"]
            jv.update(errorprone=False, ep_flags=[], ep_path=[])
        t = generated(f)
        lib = rules(t.read("plug/BUILD.bazel"))["plug"]
        self.assertFalse(lib.get("plugins"))
        self.assertEqual(lib["javacopts"], ["-Xlint:all", "-Werror"])
        self.assertFalse(json.loads(t.read("build/generated/expected.json"))["modules"]["plug"]["errorprone"])


if __name__ == "__main__":
    unittest.main()
