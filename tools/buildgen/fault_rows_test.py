"""Replays the cheap rows of build/faults/faults.tsv before the merge.

The Full workflow judges every row after the merge (build/faults/planted-fault.sh). The rows of the two commands
below need no nested Bazel, so each pull request judges them too: on an export of HEAD with the row's patch, the check
prints a line that `grep -E` matches with the row's regex, and on the clean export it prints none. As in the Full run,
the exports come from HEAD, so commit a change before you run this test.

The checkout comes from $U1_SOURCE_ROOT, as for u4_tree_test (the host sandbox hides the tree).
"""
import concurrent.futures
import glob
import os
import re
import shutil
import subprocess
import sys
import tempfile
import unittest

from tools.buildgen import testlib
from tools.buildgen.u4_tree_test import GIT_ENV, ROOT, named_calls, read

CHECK = "bazel run --config=ci //tools/buildgen -- check"
SHAPE = "bazel test --config=ci --test_output=all //ci:workflow_shape_test"
# `line 274` or `:274:`, which an unrelated edit above the line moves.
LINE_NUMBER = re.compile(r"line [0-9]|:[0-9]+:")


def rows():
    """(patch, regex, command, origin) of each row."""
    return [line.split("\t") for line in read("build/faults/faults.tsv").splitlines()[1:]]


def grep(regex, text):
    """The lines of `text` that `grep -E` matches, as the Full run matches them."""
    p = subprocess.run(["grep", "-E", "--", regex], input=text, capture_output=True, text=True)
    assert p.returncode in (0, 1), f"{regex!r}: {p.stderr}"
    return p.stdout.splitlines()


def buildgen_check(tree, tmp):
    """`buildgen check` reads the HEAD of its checkout, so the export is committed first. Under the fake bazel it also
    reports sources as uncovered and exits 1 on a clean tree, so only its lines tell a fault."""
    testlib.git(tree, "add", "-Af")
    testlib.git(tree, "commit", "-qm", "export")
    testlib.fake_bazel_on_path(tmp)
    r = testlib.run_buildgen(tree, tmp, "check", TMPDIR=tmp)
    return r.code, r.text


def workflow_shape_test(tree, tmp):
    """The script of the export, with the args of its target in the export's ci/BUILD.bazel."""
    with open(os.path.join(tree, "ci", "BUILD.bazel"), encoding="utf-8") as f:
        target = named_calls(f.read())["workflow_shape_test"][0]
    args = []
    for arg in target["args"]:
        location = re.fullmatch(r"\$\(rootpaths? (.+)\)", arg)
        if not location:
            args.append(arg)
        elif location[1] == "//.github/workflows:files":
            args += sorted(glob.glob(".github/workflows/*.yml", root_dir=tree))
        else:
            package, name = location[1].split(":")
            args.append(os.path.join(package[2:] if package else "ci", name))
    p = subprocess.run([sys.executable, "ci/workflow_shape_test.py", *args], cwd=tree, capture_output=True,
                       text=True, timeout=60)
    return p.returncode, p.stdout + p.stderr


CHECKS = {CHECK: buildgen_check, SHAPE: workflow_shape_test}


def replay(archive, scratch, command, patch):
    """(exit status, output) of the command's check on an export of HEAD, with `patch` applied unless it is None."""
    tmp = tempfile.mkdtemp(dir=scratch)
    try:
        tree = os.path.join(tmp, "tree")
        os.makedirs(tree)
        subprocess.run(["tar", "-xf", archive, "-C", tree], check=True)
        testlib.git(tree, "init", "-q")
        if patch:
            testlib.git(tree, "apply", os.path.join(ROOT, "build", "faults", patch))
        return CHECKS[command](tree, tmp)
    finally:
        shutil.rmtree(tmp)


class Table(unittest.TestCase):
    def test_c1_no_regex_pins_a_line_number(self):
        pinned = [f"{patch}: {regex}" for patch, regex, _, _ in rows() if LINE_NUMBER.search(regex)]
        self.assertEqual(pinned, [], "these rows pin a line number, which moves with any edit above it")


class Replay(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        scratch = tempfile.mkdtemp(prefix="faults-", dir=os.environ.get("TEST_TMPDIR"))
        cls.addClassCleanup(shutil.rmtree, scratch)
        archive = os.path.join(scratch, "head.tar")
        subprocess.run(["git", "archive", "-o", archive, "HEAD"], cwd=ROOT, env=GIT_ENV, check=True)
        jobs = [(command, None) for command in CHECKS]
        jobs += [(command, patch) for patch, _, command, _ in rows() if command in CHECKS]
        jobs.sort(key=lambda job: job[0] != CHECK)  # the longest first, so that none runs alone at the end
        with concurrent.futures.ThreadPoolExecutor(os.cpu_count()) as pool:
            cls.results = dict(zip(jobs, pool.map(lambda job: replay(archive, scratch, *job), jobs)))

    def judge(self, command):
        """Judges each row of `command` and returns the exit status of each replay, the clean one under None."""
        found = [(patch, regex) for patch, regex, c, _ in rows() if c == command]
        self.assertTrue(found, f"no row of build/faults/faults.tsv runs {command!r}, so nothing is replayed")
        clean_code, clean = self.results[command, None]
        codes = {None: clean_code}
        for patch, regex in found:
            codes[patch], out = self.results[command, patch]
            with self.subTest(patch=patch):
                lines = out.splitlines()
                own = [x for x in lines if x not in clean.splitlines()] or lines
                message = f"{patch}: no line matches {regex!r}. Last lines that the clean export does not print:"
                self.assertTrue(grep(regex, out), "\n".join([message, *own[-5:]]))
                self.assertEqual(grep(regex, clean), [], f"{patch}: the clean export already matches {regex!r}")
        return codes

    def test_c2_buildgen_check_rows(self):
        self.judge(CHECK)

    def test_c2_workflow_shape_rows(self):
        codes = self.judge(SHAPE)
        clean_code = codes.pop(None)
        self.assertEqual(clean_code, 0, self.results[SHAPE, None][1])
        for patch, code in codes.items():
            with self.subTest(patch=patch):
                self.assertNotEqual(code, 0, f"{patch}: the check exits 0 on the faulty export")


if __name__ == "__main__":
    unittest.main()
