"""The entries of the shipped jars against their Maven baseline (spec B8, B9).

Each jar of RELEASE_JARS must hold exactly the entries of its baseline list in build/baseline/entries,
except META-INF/maven/** (Maven's own metadata). A missing or an extra entry fails the test. The
use-gui and ModelValidator jars are fat jars that U4 builds: they are printed as pending, never as a pass.
"""
import os
import sys
import zipfile

# The Bazel jar's file name, and the baseline list it is compared with.
JARS = {"libuse-core.jar": "use-core-7.5.0.jar", "libTlaPlugin.jar": "TlaPlugin.jar"}
PENDING = ("use-gui.jar", "ModelValidatorPlugin.jar")
IGNORED = "META-INF/maven/"


def root(rel):
    return os.path.join(os.environ["TEST_SRCDIR"], rel)


def baseline_of(name):
    for path in os.environ["RELEASE_BASELINE"].split():
        if os.path.basename(path) == name + ".txt":
            with open(root(path), encoding="utf-8") as f:
                return {line.rstrip("\n") for line in f if line.strip()}
    raise SystemExit(f"release_entries_test: no baseline for {name}")


def entries_of(jar):
    with zipfile.ZipFile(jar) as z:
        return {n for n in z.namelist() if not n.startswith(IGNORED)}


def main():
    failures = []
    for name in PENDING:
        print(f"{name}: pending U4")
    for rel in os.environ["RELEASE_JARS"].split():
        name = JARS[os.path.basename(rel)]
        want = {x for x in baseline_of(name) if not x.startswith(IGNORED)}
        got = entries_of(root(rel))
        before = len(failures)
        for e in sorted(want - got):
            failures.append(f"{name}: missing {e}")
        for e in sorted(got - want):
            failures.append(f"{name}: extra {e}")
        if len(failures) == before:
            print(f"{name}: {len(got)} entries match the Maven baseline")
    for line in failures:
        print(line, file=sys.stderr)
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
