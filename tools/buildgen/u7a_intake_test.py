"""Lot A of U7 (spec 3, A16 and A17): `ci/upstream-intake.sh pick` on an upstream commit that changes a pom.xml the fork
deleted. The POM change reaches build/model.toml through the real generator, the POM stays deleted, and the rest of the
commit is taken. A17 replays the two POM changes of upstream commit 4561feb5 of useocl/use (the blobs are fixtures).

The synthetic upstream is a side branch of the fork's own repository: the pick takes a commit whose parent holds the POM
and whose target branch lacks it, which git reports as a modify/delete conflict.
"""
import os
import subprocess
import tomllib
import unittest

from tools.buildgen import testlib as T
from tools.buildgen.u7a_generate_test import POM, blob, pom

SCRIPT = os.path.join(T.RUNFILES, os.environ.get("INTAKE_SCRIPT", "ci/upstream-intake.sh"))
U7 = os.path.join(T.RUNFILES, "ci", "test-upstream-intake")
JDT = "org.eclipse.jdt:org.eclipse.jdt.annotation"


def fixture_blob(t, name):
    return subprocess.run(["git", "hash-object", "-w", os.path.join(U7, name)], cwd=t.root, capture_output=True,
                          text=True, check=True, env={**T.GIT_ENV, "PATH": "/usr/bin:/bin"}).stdout.strip()


def read_fixture(name):
    with open(os.path.join(U7, name)) as f:
        return f.read()


def upstream_commit(t, files, message):
    """Commit `files` on the branch `upstream` (created from HEAD at the first call), then return to the main branch."""
    if "upstream" not in T.git(t.root, "branch", "--list", "upstream"):
        T.git(t.root, "branch", "upstream")
    T.git(t.root, "checkout", "-q", "upstream")
    for rel, text in files.items():
        t.write(rel, text)
    T.git(t.root, "add", "-A")
    T.git(t.root, "commit", "-q", "-m", message)
    sha = T.git(t.root, "rev-parse", "HEAD").strip()
    T.git(t.root, "checkout", "-q", "main")
    return sha


def pick(t, commit):
    t.write("ci/upstream-intake.sh", open(SCRIPT).read())
    os.chmod(t.path("ci/upstream-intake.sh"), 0o755)
    t.commit("intake script")
    env = {"PATH": t.bin + ":/usr/bin:/bin", "HOME": t.tmp, "LC_ALL": "C", "BUILD_WORKSPACE_DIRECTORY": t.root,
           "TEST_TMPDIR": t.tmp, "BUILDGEN": T.BUILDGEN, **T.GIT_ENV}
    return T.Run(subprocess.run(["bash", "ci/upstream-intake.sh", "pick", commit], cwd=t.root, env=env,
                                capture_output=True, text=True, timeout=300))


def head_message(t):
    return T.git(t.root, "show", "-s", "--format=%B", "HEAD")


def head_has(t, rel):
    p = subprocess.run(["git", "cat-file", "-e", f"HEAD:{rel}"], cwd=t.root, capture_output=True,
                       env={**T.GIT_ENV, "PATH": "/usr/bin:/bin"})
    return p.returncode == 0


def model_at_head(t):
    return tomllib.loads(T.git(t.root, "show", "HEAD:build/model.toml"))


class SyntheticPick(unittest.TestCase):
    def test_a16_a_pom_change_reaches_the_model_and_the_pom_stays_deleted(self):
        t = T.Tree()
        v1, v2 = pom(), pom(apiguardian_extra="<scope>provided</scope>")
        src = "alpha/src/main/java/org/example/Alpha.java"
        u = upstream_commit(t, {POM: v1}, "add the pom")
        u = upstream_commit(t, {POM: v2, src: t.read(src) + "// upstream edit\n"}, "Change the scope (#1)")
        m = t.model()
        m["upstream_pom"] = {POM: blob(t, v1)}
        t.set_model(m)
        t.generate()
        r = pick(t, u)
        self.assertEqual(r.code, 0, r.text)
        self.assertTrue(head_message(t).rstrip().endswith(f"(cherry picked from commit {u})"), head_message(t))
        self.assertFalse(head_has(t, POM), "the POM stays deleted")
        self.assertIn("// upstream edit", T.git(t.root, "show", f"HEAD:{src}"))
        mod = model_at_head(t)
        dep = next(d for d in next(x for x in mod["module"] if x["path"] == "alpha")["deps"]
                   if d["dep"] == "org.apiguardian:apiguardian-api")
        self.assertEqual(dep["scope"], "provided")
        self.assertEqual(mod["upstream_pom"][POM], blob(t, v2))
        self.assertEqual(t.changed_paths(), [], "the pick leaves a clean tree: the model and the generated files are committed")

    def test_a_pick_with_no_pom_change_is_as_before(self):
        t = T.Tree()
        src = "alpha/src/main/java/org/example/Alpha.java"
        u = upstream_commit(t, {src: t.read(src) + "// upstream edit\n"}, "Edit a source")
        r = pick(t, u)
        self.assertEqual(r.code, 0, r.text)
        self.assertIn("// upstream edit", T.git(t.root, "show", f"HEAD:{src}"))


class Replay(unittest.TestCase):
    """A17: the real change of upstream 4561feb5 to use-core/pom.xml and use-gui/pom.xml."""

    def test_a17_the_two_real_pom_changes_reach_the_model(self):
        t = T.Tree("import-pom")
        core, gui = "use-core/pom.xml", "use-gui/pom.xml"
        old_core, old_gui = fixture_blob(t, "use-core.before.xml.in"), fixture_blob(t, "use-gui.before.xml.in")
        new_core, new_gui = fixture_blob(t, "use-core.after.xml.in"), fixture_blob(t, "use-gui.after.xml.in")
        upstream_commit(t, {core: read_fixture("use-core.before.xml.in"), gui: read_fixture("use-gui.before.xml.in")}, "parent")
        u = upstream_commit(t, {core: read_fixture("use-core.after.xml.in"), gui: read_fixture("use-gui.after.xml.in")},
                            "Do not ship the EPL-2.0 JDT null annotations")
        m = t.model()
        m["resolution"][0]["artifacts"].append(JDT + ":2.2.600")
        for mod, scope, runtime in zip(m["module"], ("compile", "provided"), ([JDT + ":2.2.600"], [])):
            mod["deps"] = [{"dep": JDT, "scope": scope}]
            mod["classpath"] = {"runtime": runtime, "test": [JDT + ":2.2.600"]}
        m["upstream_pom"] = {core: old_core, gui: old_gui}
        t.set_model(m)
        t.generate()
        r = pick(t, u)
        self.assertEqual(r.code, 0, r.text)
        self.assertFalse(head_has(t, core) or head_has(t, gui), "both POMs stay deleted")
        mod = model_at_head(t)
        deps = {x["path"]: x["deps"] for x in mod["module"]}
        self.assertEqual(deps["use-core"], [{"dep": JDT, "scope": "compile", "optional": True}])
        self.assertEqual(deps["use-gui"], [{"dep": JDT, "scope": "provided"}])
        self.assertEqual(mod["upstream_pom"], {core: new_core, gui: new_gui})
        self.assertIn(f"(cherry picked from commit {u})", head_message(t))


if __name__ == "__main__":
    unittest.main()
