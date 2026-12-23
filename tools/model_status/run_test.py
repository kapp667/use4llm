"""Tests of run_jvm(java, home, root, model, tool, timeout): the folder in which each tool runs.

`java` is a shell script that each test writes, so no JVM starts. Its output is the transcript, so it
reports what a real run would see: the files it opens by their bare names, its arguments and its folder.
`root` is a temporary checkout that holds a model with companion files next to it.
"""
import os
import sys
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import classify
import run  # the module under test

MODEL = os.path.join("models", "m.use")
NEIGHBORS = {
    "m.use": "model M\n",
    "other.cmd": "text of other.cmd\n",
    os.path.join("sub", "t043.assl"): "text of t043.assl\n",
    "run.cmd": "text of the run.cmd next to the model\n",
}


def read(path):
    with open(path, encoding="utf-8") as f:
        return f.read()


def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        f.write(text)


def files_under(folder):
    return {
        os.path.relpath(os.path.join(parent, name), folder): read(os.path.join(parent, name))
        for parent, _, names in os.walk(folder)
        for name in names
    }


class RunJvm(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = os.path.join(tmp.name, "checkout")
        self.home = os.path.join(tmp.name, "home")
        self.java = os.path.join(tmp.name, "java")
        for name, text in NEIGHBORS.items():
            write(os.path.join(self.root, "models", name), text)

    def run_script(self, script, tool):
        """Runs run_jvm with `script` as java and returns the lines it printed."""
        write(self.java, "#!/bin/sh\n" + script)
        os.chmod(self.java, 0o755)
        transcript, timed_out = run.run_jvm(self.java, self.home, self.root, MODEL, tool, 30)
        self.assertFalse(timed_out)
        return transcript.splitlines()

    def test_use_finds_the_files_next_to_the_model_by_their_bare_names(self):
        lines = self.run_script("cat other.cmd sub/t043.assl\n", "use")
        self.assertEqual(lines, ["text of other.cmd", "text of t043.assl"])

    def test_what_use_writes_stays_out_of_the_checkout_and_the_copy_is_removed(self):
        before = files_under(self.root)
        lines = self.run_script(
            "pwd\n"
            "cat other.cmd sub/t043.assl\n"
            "echo overwritten > other.cmd\n"
            "echo overwritten > sub/t043.assl\n"
            "echo new > created.txt\n"
            "echo new > sub/created.txt\n"
            "cat other.cmd sub/t043.assl created.txt sub/created.txt\n",
            "use",
        )
        self.assertEqual(
            lines[1:],
            ["text of other.cmd", "text of t043.assl", "overwritten", "overwritten", "new", "new"],
        )
        self.assertEqual(files_under(self.root), before)
        self.assertFalse(os.path.exists(lines[0]), "the folder of the run is still there")

    def test_use_gets_the_model_of_the_checkout_and_its_own_command_file(self):
        before = files_under(self.root)
        lines = self.run_script('for arg; do printf "%s\\n" "$arg"; done\necho ---\ncat run.cmd\n', "use")
        end_of_arguments = lines.index("---")
        self.assertEqual(lines[end_of_arguments - 2:end_of_arguments], [os.path.join(self.root, MODEL), "run.cmd"])
        self.assertEqual(lines[end_of_arguments + 1:], ["check", classify.SENTINEL_COMMAND])
        self.assertEqual(files_under(self.root), before)

    def test_the_other_tools_start_without_the_files_next_to_the_model(self):
        for tool in classify.TOOLS:
            if tool == "use":
                continue
            with self.subTest(tool):
                lines = self.run_script("find . -type f -o -type l\n", tool)
                self.assertEqual(lines, ["./run.cmd"])


if __name__ == "__main__":
    unittest.main()
