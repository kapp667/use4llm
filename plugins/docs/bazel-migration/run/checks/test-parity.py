#!/usr/bin/env python3
"""Claim (finish predicate point 3): every Surefire and Failsafe test case of the Maven base runs
under Bazel with the same verdict.

Usage: test-parity.py <maven reports dir> <bazel test xml dir> [<moved file>]
  Both folders are searched recursively for JUnit XML files (`TEST-*.xml` from Surefire and
  Failsafe, `test.xml` under bazel-testlogs).
  <moved file> lists, one `<class>#<case name as Maven writes it>` per line (a line that starts with
  `#` is a comment), the Maven cases that the Bazel build runs as other targets, as a decision
  row names.
Case keys:
  A plain test method is compared by (class, name). A dynamic or templated test is written as
  `name[N]`, `name()[N]` or `name() <display name>` by Surefire, Failsafe and the Bazel runner,
  and Failsafe numbers them where Bazel names them, so each such case counts under
  (class, `name[*]`) and the two sides compare the count per verdict. A Bazel testcase with no
  class is a non-JUnit test target (a shell test); it has no Maven case to match and is skipped.
Pass predicate: for every key, both sides have the same number of cases with each verdict (pass,
  failure, error or skipped). Exit 0 on pass, 1 on fail with one line per difference.
Broken variant: the Maven reports of the TLA+ plugin without the test classes of the packages
  arch, harness, model, read, shell, tlc and api, which the first Bazel prototype never ported.
"""
import collections
import glob
import os
import re
import sys
import xml.etree.ElementTree as ET

DYNAMIC = re.compile(r"(\w+)(?:\(\)\[\d+\]|\[\d+\]|\(\) .+)$")

def cases(root, moved=()):
    out = collections.Counter()
    for f in glob.glob(os.path.join(root, "**", "*.xml"), recursive=True):
        try:
            tree = ET.parse(f)
        except ET.ParseError:
            continue
        for tc in tree.iter("testcase"):
            cls = tc.get("classname", "")
            if not cls:
                continue
            name = tc.get("name", "")
            if f"{cls}#{name}" in moved:
                continue
            m = DYNAMIC.fullmatch(name)
            name = m.group(1) + "[*]" if m else re.sub(r"\(\)$", "", name)
            v = "pass"
            for k in ("failure", "error", "skipped"):
                if tc.find(k) is not None:
                    v = k
            out[(cls, name, v)] += 1
    return out

moved = set()
if len(sys.argv) > 3:
    with open(sys.argv[3]) as listing:
        moved = {line.strip() for line in listing if line.strip() and not line.startswith("#")}
maven, bazel = cases(sys.argv[1], moved), cases(sys.argv[2])
diffs = []
for k in sorted(maven.keys() | bazel.keys()):
    if maven[k] != bazel[k]:
        diffs.append(f"{k[0]}#{k[1]} ({k[2]}): maven {maven[k]}, bazel {bazel[k]}")
for d in diffs[:20]:
    print(d)
print(f"maven: {sum(maven.values())} cases; bazel: {sum(bazel.values())} cases; {len(diffs)} differences")
print("PASS" if not diffs and maven else "FAIL")
sys.exit(0 if not diffs and maven else 1)
