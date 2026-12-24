#!/usr/bin/env python3
"""Claim (condition 3): the steps chunks cover every body of the steps check, each body once.

Usage: chunk-coverage.py <chunks.tsv> [steps_check.py]
  chunks.tsv: one line per chunk, `<chunk name>\t<body index>,<body index>,...`, where a range
  `a-b` stands for a to b inclusive. The default steps_check.py is the one of the
  verify-tla-plugin-steps skill in the repository in the current folder.
Pass predicate: the indices of all chunks together are exactly 0 to len(bodies()) - 1, and no
  index is in two chunks. Exit 0 on pass, 1 on fail with the missing and repeated indices.
Broken variants: a list with one body dropped (the planted fault of condition 3), and a list of
  4 chunks of 20 bodies, the size that the chunk experiment ran.
"""
import importlib.util, os, sys

path = sys.argv[2] if len(sys.argv) > 2 else ".claude/skills/verify-tla-plugin-steps/steps_check.py"
spec = importlib.util.spec_from_file_location("steps_check", path)
mod = importlib.util.module_from_spec(spec)
sys.path.insert(0, os.path.dirname(os.path.abspath(path)))
spec.loader.exec_module(mod)
n = len(mod.bodies())
seen = {}
for line in open(sys.argv[1]):
    if not line.strip() or line.startswith("#"):
        continue
    name, idx = line.rstrip("\n").split("\t")
    for part in idx.split(","):
        a, _, b = part.partition("-")
        for i in range(int(a), int(b or a) + 1):
            seen.setdefault(i, []).append(name)
missing = [i for i in range(n) if i not in seen]
twice = {i: c for i, c in seen.items() if len(c) > 1}
extra = [i for i in seen if i >= n]
def span(xs):
    return f"{len(xs)} ({xs[0]}..{xs[-1]})" if xs else "0"
print(f"bodies: {n}; chunks cover {len(seen)}; missing {span(missing)}; repeated {len(twice)}; out of range {len(extra)}")
ok = not missing and not twice and not extra
print("PASS: every body is in exactly one chunk" if ok else "FAIL: the chunks do not cover each body once")
sys.exit(0 if ok else 1)
