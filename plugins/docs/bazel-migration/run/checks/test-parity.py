#!/usr/bin/env python3
"""Claim (finish predicate point 3): every Surefire and Failsafe test case of the Maven base runs
under Bazel with the same verdict.

Usage: test-parity.py <maven reports dir> <bazel test xml dir>
  Both folders are searched recursively for JUnit XML files (`TEST-*.xml` from Surefire and
  Failsafe, `test.xml` under bazel-testlogs).
Pass predicate: the set of (class, test case) pairs is the same on both sides, and each pair has
  the same verdict (pass, fail, error or skipped). Exit 0 on pass, 1 on fail with one line per
  difference.
Broken variant: the Maven reports of the TLA+ plugin without the test classes of the packages
  arch, harness, model, read, shell, tlc and api, which the first Bazel prototype never ported.
"""
import glob, os, re, sys, xml.etree.ElementTree as ET

def cases(root):
    out = {}
    for f in glob.glob(os.path.join(root, "**", "*.xml"), recursive=True):
        try:
            tree = ET.parse(f)
        except ET.ParseError:
            continue
        for tc in tree.iter("testcase"):
            name = re.sub(r"\(\)$", "", tc.get("name", ""))
            v = "pass"
            for k in ("failure", "error", "skipped"):
                if tc.find(k) is not None:
                    v = k
            out[(tc.get("classname", ""), name)] = v
    return out

maven, bazel = cases(sys.argv[1]), cases(sys.argv[2])
diffs = [f"only in Maven: {c}#{n}" for c, n in sorted(maven.keys() - bazel.keys())]
diffs += [f"only in Bazel: {c}#{n}" for c, n in sorted(bazel.keys() - maven.keys())]
diffs += [f"verdict {maven[k]} -> {bazel[k]}: {k[0]}#{k[1]}" for k in sorted(maven.keys() & bazel.keys()) if maven[k] != bazel[k]]
for d in diffs[:20]:
    print(d)
print(f"maven: {len(maven)} cases; bazel: {len(bazel)} cases; {len(diffs)} differences")
print("PASS" if not diffs and maven else "FAIL")
sys.exit(0 if not diffs and maven else 1)
