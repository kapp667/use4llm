#!/usr/bin/env python3
"""Fail when a test class of a built module wrote no Surefire or Failsafe report.

A test class that the JUnit Platform cannot run, such as a JUnit 4 class with no vintage engine,
writes no report, and Maven reports nothing (kapp667/use4llm#4).

Usage, from the checkout, after the build: python3 ci/check-surefire-reports.py
A module is built when its folder holds target/. A test class is a tracked .java file under the
module's test source folder that its Surefire or Failsafe includes select and its excludes do not,
holds a test (@Test, @ParameterizedTest, @RunWith, @Suite or extends TestCase) and is not abstract.
Surefire runs in every module. Failsafe runs where the module's pom.xml declares it. With no
<includes>, each plugin uses its default patterns. Each test class needs
target/surefire-reports/TEST-<class>.xml or target/failsafe-reports/TEST-<class>.xml.
Exit 0: every test class wrote a report. Exit 1: each class with no report is printed. Exit 2: no
module is built.
"""
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

NS = {"m": "http://maven.apache.org/POM/4.0.0"}
DEFAULTS = {
    "maven-surefire-plugin": ["**/Test*.java", "**/*Test.java", "**/*Tests.java", "**/*TestCase.java"],
    "maven-failsafe-plugin": ["**/IT*.java", "**/*IT.java", "**/*ITCase.java"],
}
TEST = re.compile(r"@Test\b|@ParameterizedTest\b|@RunWith\b|@Suite\b|\bextends\s+(?:junit\.framework\.)?TestCase\b")
ABSTRACT = re.compile(r"\babstract\s+class\b")


def pattern(glob):
    """A Surefire include or exclude pattern as a regular expression on the relative path."""
    glob = glob.strip().replace(".class", ".java")
    if "/" not in glob:
        glob = "**/" + glob
    out = ""
    for token in re.split(r"(\*\*/|\*|\?)", glob):
        out += {"**/": "(?:.*/)?", "*": "[^/]*", "?": "[^/]"}.get(token, re.escape(token))
    return re.compile(out + "$")


def selection(project):
    """(includes, excludes) per test plugin that runs in the module."""
    plugins = {p.findtext("m:artifactId", namespaces=NS): p for p in project.findall("m:build/m:plugins/m:plugin", NS)}
    result = []
    for name, default in DEFAULTS.items():
        plugin = plugins.get(name)
        if plugin is None and name == "maven-failsafe-plugin":
            continue
        conf = plugin.find("m:configuration", NS) if plugin is not None else None
        inc = [e.text for e in conf.findall("m:includes/m:include", NS)] if conf is not None else []
        exc = [e.text for e in conf.findall("m:excludes/m:exclude", NS)] if conf is not None else []
        result.append(([pattern(g) for g in inc or default], [pattern(g) for g in exc]))
    return result


def main():
    root = subprocess.run(["git", "rev-parse", "--show-toplevel"], check=True, capture_output=True, text=True).stdout.strip()
    files = subprocess.run(["git", "-C", root, "ls-files"], check=True, capture_output=True, text=True).stdout.split("\n")
    poms = [f for f in files if (f == "pom.xml" or f.endswith("/pom.xml")) and "/src/" not in "/" + f]
    built, missing, count = 0, [], 0
    for pom in poms:
        folder = os.path.dirname(pom)
        if not os.path.isdir(os.path.join(root, folder, "target")):
            continue
        built += 1
        project = ET.parse(os.path.join(root, pom)).getroot()
        testdir = project.findtext("m:build/m:testSourceDirectory", namespaces=NS) or "src/test/java"
        prefix = os.path.normpath(os.path.join(folder, testdir)) + "/"
        plugins = selection(project)
        for f in files:
            if not (f.startswith(prefix) and f.endswith(".java")):
                continue
            rel = f[len(prefix):]
            if not any(any(i.match(rel) for i in inc) and not any(e.match(rel) for e in exc) for inc, exc in plugins):
                continue
            with open(os.path.join(root, f), encoding="utf-8", errors="replace") as source:
                text = source.read()
            if not TEST.search(text) or ABSTRACT.search(text):
                continue
            count += 1
            name = rel[: -len(".java")].replace("/", ".")
            if not any(os.path.isfile(os.path.join(root, folder, "target", d, f"TEST-{name}.xml"))
                       for d in ("surefire-reports", "failsafe-reports")):
                missing.append(f)
    if built == 0:
        print("check-surefire-reports: missing input, no module folder holds target/", file=sys.stderr)
        return 2
    for f in missing:
        print(f"check-surefire-reports: {f} holds tests and wrote no Surefire or Failsafe report", file=sys.stderr)
    if missing:
        return 1
    print(f"check-surefire-reports: each of {count} test classes in {built} built modules wrote a report")
    return 0


if __name__ == "__main__":
    sys.exit(main())
