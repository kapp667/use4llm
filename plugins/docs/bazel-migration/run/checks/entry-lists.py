#!/usr/bin/env python3
"""Claim (finish predicate point 4): a jar or zip that Bazel builds has the entries of the Maven
base, except for listed entries.

Usage: entry-lists.py <maven: .jar, .zip or entry list> <bazel: .jar, .zip or entry list> [allow.txt]
  An entry list holds one entry name per line. allow.txt holds one regular expression per line;
  an entry that matches one on either side is left out of the comparison.
Pass predicate: after the allowed entries are left out, both sides have the same set of file
  entries (directory entries, which end in `/`, are ignored). Exit 0 on pass, 1 on fail with the
  first differences.
Broken variant: the use-core jar of the Maven base without `module-info.class`, the entry that a
  class-path build of use-core does not produce.
"""
import re, sys, zipfile

def entries(p):
    if zipfile.is_zipfile(p):
        names = zipfile.ZipFile(p).namelist()
    else:
        names = [l.rstrip("\n") for l in open(p)]
    return {n for n in names if n and not n.endswith("/")}

allow = [re.compile(l.strip()) for l in open(sys.argv[3]) if l.strip() and not l.startswith("#")] if len(sys.argv) > 3 else []
keep = lambda s: {n for n in s if not any(a.search(n) for a in allow)}
m, b = keep(entries(sys.argv[1])), keep(entries(sys.argv[2]))
diffs = [f"only in Maven: {n}" for n in sorted(m - b)] + [f"only in Bazel: {n}" for n in sorted(b - m)]
for d in diffs[:20]:
    print(d)
print(f"maven: {len(m)} entries; bazel: {len(b)} entries; {len(diffs)} differences")
print("PASS" if not diffs else "FAIL")
sys.exit(0 if not diffs else 1)
