"""The release zip against its Maven base (spec A2 to A10, A16, A17, R11).

Inputs, all runfiles paths in the environment:
  RELEASE_ZIP             the zip that //use-assembly:release_zip builds
  RELEASE_BASELINE        the lists of build/baseline/entries (zip, jars; use-gui.jar.txt.gz is gzipped)
  RELEASE_THIRD_PARTY     build/generated/THIRD-PARTY.txt
  RELEASE_PLUGIN_SOURCES  the four prebuilt plugin jars of use-assembly/src/main/resources/plugins

The zip must hold exactly the entries of its baseline, directory entries included (modes: directories and bin/*
0755, every other file 0644). Each jar inside it must hold the entries of its own baseline, except META-INF/maven/**
(Maven's metadata), with the manifest keys of the Maven jar. A plugin jar must not hold a provided dependency
(lombok/). Every failure is one line on stderr, and the exit status is 1.
"""
import gzip
import os
import stat
import sys
import zipfile
from io import BytesIO

TOP = "use-7.5.0/"
IGNORED = "META-INF/maven/"
JARS = ("lib/use-core-7.5.0.jar", "lib/use-gui.jar", "lib/plugins/TlaPlugin.jar", "lib/plugins/ModelValidatorPlugin.jar")
PLUGIN_JARS = JARS[2:]
FOREIGN_PLUGINS = ("AssociationExtend.jar", "OCLComplexityPlugin5.1.0.jar", "ObjectToClassPlugin-2.0.jar", "use-filmstrip.jar")
MANIFESTS = {
    "lib/use-gui.jar": {"Main-Class": "org.tzi.use.main.gui.Main", "Class-Path": "../lib/"},
    "lib/plugins/TlaPlugin.jar": {"Main-Class": "org.tzi.use.tla.shell.TlaPlugin"},
    "lib/plugins/ModelValidatorPlugin.jar": {
        "Main-Class": "org.tzi.use.kodkod.plugin.KodkodPlugin", "Plugin-Name": "KodkodPlugin",
        "Plugin-Version": "0.1", "Plugin-Publisher": "Hendrik Reitmann"},
}
# What the optional use-core dependency (org.eclipse.jdt.annotation) would leave in the fat jar (A16).
OPTIONAL_LEAKS = ("org/eclipse/jdt/", "src/org/eclipse/", ".api_description", "about.html", "build-data.properties", "bundle.properties")


def root(rel):
    return os.path.join(os.environ["TEST_SRCDIR"], rel)


def baseline(name):
    for path in os.environ["RELEASE_BASELINE"].split():
        base = os.path.basename(path)
        if base == name + ".txt":
            with open(root(path), encoding="utf-8") as f:
                return [x.rstrip("\n") for x in f if x.strip()]
        if base == name + ".txt.gz":
            with gzip.open(root(path), "rt", encoding="utf-8") as f:
                return [x.rstrip("\n") for x in f if x.strip()]
    raise SystemExit(f"release_entries_test: no baseline for {name}")


def manifest(z):
    out = {}
    for line in z.read("META-INF/MANIFEST.MF").decode("utf-8").replace("\r\n ", "").splitlines():
        if ": " in line:
            k, v = line.split(": ", 1)
            out[k] = v
    return out


def diff(label, want, got, failures):
    for e in sorted(set(want) - set(got)):
        failures.append(f"{label}: missing {e}")
    for e in sorted(set(got) - set(want)):
        failures.append(f"{label}: extra {e}")
    return set(want) == set(got)


def check_zip(z, failures):
    names = [i.filename for i in z.infolist()]
    if diff("use-7.5.0-use-bin.zip", baseline("use-7.5.0-use-bin.zip"), names, failures):
        print(f"use-7.5.0-use-bin.zip: {len(names)} entries match the Maven baseline")
    for i in z.infolist():
        want = 0o755 if i.is_dir() or i.filename.startswith(TOP + "bin/") else 0o644
        got = stat.S_IMODE(i.external_attr >> 16)
        if got != want:
            failures.append(f"{i.filename}: mode {got:04o}, want {want:04o}")
    with open(root(os.environ["RELEASE_THIRD_PARTY"]), "rb") as f:
        if z.read(TOP + "THIRD-PARTY.txt") != f.read():
            failures.append("THIRD-PARTY.txt: differs from build/generated/THIRD-PARTY.txt")
    sources = {os.path.basename(p): p for p in os.environ["RELEASE_PLUGIN_SOURCES"].split()}
    for jar in FOREIGN_PLUGINS:
        with open(root(sources[jar]), "rb") as f:
            if z.read(TOP + "lib/plugins/" + jar) != f.read():
                failures.append(f"lib/plugins/{jar}: differs from use-assembly/src/main/resources/plugins/{jar}")


def check_jar(z, rel, failures):
    name = os.path.basename(rel)
    with zipfile.ZipFile(BytesIO(z.read(TOP + rel))) as jar:
        got = [n for n in jar.namelist() if not n.startswith(IGNORED)]
        want = [x for x in baseline(name) if not x.startswith(IGNORED)]
        if diff(name, want, got, failures):
            print(f"{name}: {len(got)} entries match the Maven baseline")
        if rel in PLUGIN_JARS and any(n.startswith("lombok/") for n in got):
            failures.append(f"provided dep: {TOP}{rel} holds lombok/")
        if rel == "lib/use-gui.jar":
            for n in got:
                if n.startswith(OPTIONAL_LEAKS):
                    failures.append(f"optional dep: {name} holds {n}")
        have = manifest(jar)
        for k, v in MANIFESTS.get(rel, {}).items():
            if have.get(k) != v:
                failures.append(f"{name}: manifest {k} is {have.get(k)!r}, want {v!r}")


def main():
    failures = []
    with zipfile.ZipFile(root(os.environ["RELEASE_ZIP"])) as z:
        check_zip(z, failures)
        for rel in JARS:
            check_jar(z, rel, failures)
    for line in failures:
        print(line, file=sys.stderr)
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
