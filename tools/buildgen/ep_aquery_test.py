"""Claims A12 and A13 (spec 3.2): `bazel run //build:ep_aquery -- dump.json`.

The dump is `bazel aquery --include_param_files --output=jsonproto 'mnemonic(Javac, //...)'`. The
base fixture holds the Javac action of //plugins/TlaPlugin:TlaPlugin exactly as Bazel 8.4.2 printed
it for the scaffold (run A4-aquery of the spec, the source list cut to two files). Each fault edits
that dump the way the fault edits the build, and each is paired with the passing dump.
"""
import copy
import json
import os
import re
import subprocess
import tempfile
import unittest

from tools.buildgen import testlib as T

EP_AQUERY = os.path.join(T.RUNFILES, os.environ.get("EP_AQUERY", "build/ep_aquery"))
BASE = os.path.join(T.FIXTURES, "aquery", "tla-javac.json")
TLA = "//plugins/TlaPlugin:TlaPlugin"
TEST_LIB = "//plugins/TlaPlugin:test_lib"
PARAMS = "bazel-out/k8-fastbuild/bin/plugins/TlaPlugin/libTlaPlugin.jar-0.params"
FIRST_BUILDER_ARG = "--output"  # the builder's own options start here, after `java ... -jar <builder>`


def load():
    with open(BASE) as f:
        return json.load(f)


def with_param_file(dump):
    """The form `--include_param_files` gives: the options sit in a param file the command line names."""
    d = copy.deepcopy(dump)
    for a in d["actions"]:
        i = a["arguments"].index(FIRST_BUILDER_ARG)
        a["paramFiles"] = [{"path": PARAMS, "arguments": a["arguments"][i:]}]
        a["arguments"] = a["arguments"][:i] + ["@" + PARAMS]
    return d


def without_param_contents(dump):
    d = with_param_file(dump)
    for a in d["actions"]:
        del a["paramFiles"]
    return d


def args_of(action):
    """Every option of an action, whether it is inline or in its param file."""
    return action["arguments"] if "paramFiles" not in action else action["paramFiles"][0]["arguments"]


def set_args(dump, label, fn):
    d = copy.deepcopy(dump)
    tid = next(t["id"] for t in d["targets"] if t["label"] == label)
    for a in d["actions"]:
        if a["targetId"] == tid:
            holder = a["paramFiles"][0] if "paramFiles" in a else a
            holder["arguments"] = fn(holder["arguments"])
    return d


def add_test_lib(dump):
    """A Javac action for test_lib as Maven compiles tests: no plugin, no lint, no Error Prone path."""
    d = copy.deepcopy(dump)
    act = copy.deepcopy(d["actions"][0])
    d["targets"].append({"id": 99, "label": TEST_LIB, "ruleClassId": d["targets"][0]["ruleClassId"]})
    act["targetId"] = 99

    def strip(args):
        out, skip = [], False
        for x in args:
            if skip:
                skip = x != "--"
                if skip:
                    continue
            if x == "--processorpath":
                skip = True
                continue
            if "Xplugin" in x or x in ("-Werror", "-Xlint:all") or x.startswith("-Xep:"):
                continue
            out.append(x)
        return out

    holder = act["paramFiles"][0] if "paramFiles" in act else act
    holder["arguments"] = strip(holder["arguments"])
    d["actions"].append(act)
    return d


class EpAquery(unittest.TestCase):
    def run_check(self, dump):
        tmp = tempfile.mkdtemp(prefix="aq-", dir=os.environ.get("TEST_TMPDIR"))
        path = os.path.join(tmp, "dump.json")
        with open(path, "w") as f:
            json.dump(dump, f)
        p = subprocess.run([EP_AQUERY, path], capture_output=True, text=True, timeout=120, cwd=tmp)
        return p.returncode, p.stdout + p.stderr

    def assertRefused(self, dump, *patterns):
        code, text = self.run_check(dump)
        self.assertEqual(code, 1, text)
        for pat in patterns:
            self.assertRegex(text, pat)

    # A12
    def test_a12_the_scaffold_dump_passes(self):
        code, text = self.run_check(load())
        self.assertEqual(code, 0, text)

    def test_a12_the_dump_with_param_file_contents_passes(self):
        code, text = self.run_check(with_param_file(load()))
        self.assertEqual(code, 0, text)

    def test_a12_a_test_library_without_error_prone_passes(self):
        for name, dump in (("inline", add_test_lib(load())), ("params", with_param_file(add_test_lib(load())))):
            with self.subTest(form=name):
                code, text = self.run_check(dump)
                self.assertEqual(code, 0, text)

    # A13 (a)
    def test_a13a_no_plugin_argument_fails_naming_the_target(self):
        d = set_args(load(), TLA, lambda a: [x for x in a if "-Xplugin:ErrorProne" not in x])
        self.assertRefused(d, re.escape(TLA + ": ep_on action carries no -Xplugin:ErrorProne"))

    def test_a13a_a_plugin_argument_split_in_tokens_fails(self):
        """R12: unquoted, javac sees `-Xplugin:ErrorProne` and separate -Xep options."""
        def split(a):
            out = []
            for x in a:
                out += x.split(" ") if x.startswith("-Xplugin:ErrorProne") else [x]
            return out
        self.assertRefused(set_args(load(), TLA, split), re.escape(TLA))

    # A13 (b): error_prone_core never rides a processor path. The full JavaBuilder embeds Error Prone,
    # so a jar on the path would name one version while the builder runs another.
    def test_a13b_error_prone_core_on_the_processor_path_fails(self):
        jar = ("bazel-out/k8-opt-exec-ST-d57f47055a04/bin/external/rules_jvm_external++maven+m2_tla/"
               "com/google/errorprone/error_prone_core/2.41.0/processed_error_prone_core-2.41.0.jar")

        def add(a):
            i = a.index("--processorpath")
            return a[: i + 1] + [jar] + a[i + 1 :]

        for name, wrap in (("inline", lambda d: d), ("params", with_param_file)):
            with self.subTest(form=name):
                self.assertRefused(wrap(set_args(load(), TLA, add)), r"ep_aquery: .*error_prone_core.*processor ?path")

    # A13 (c)
    def test_a13c_the_vanilla_java_builder_fails_naming_the_builder(self):
        # the builder sits in the command line, not in the param file
        d = copy.deepcopy(load())
        for a in d["actions"]:
            a["arguments"] = [x.replace("JavaBuilder_deploy.jar", "VanillaJavaBuilder_deploy.jar") for x in a["arguments"]]
        self.assertRefused(
            d,
            re.escape(f"ep_aquery: {TLA}: javac builder VanillaJavaBuilder_deploy.jar, expected JavaBuilder_deploy.jar"),
        )

    def test_a13c_the_full_java_builder_passes(self):
        code, text = self.run_check(load())
        self.assertEqual(code, 0, text)

    # A13 (d)
    def test_a13d_a_dump_without_param_file_contents_is_never_a_pass(self):
        self.assertRefused(without_param_contents(load()), re.escape("dump has no param file contents"))

    # never silent (zero cases)
    def test_a_dump_with_no_action_of_the_plugin_module_fails(self):
        d = load()
        d["actions"] = []
        code, text = self.run_check(d)
        self.assertEqual(code, 1, text)


if __name__ == "__main__":
    unittest.main()
