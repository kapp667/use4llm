#!/usr/bin/env python3
"""Claim: each module builds and tests against the versions Maven resolves for it, although two
modules resolve one artifact at two versions.

Usage: version-skew.py <maven-base dir> <lock.json>...
  maven-base dir holds one folder per module with the module's `deps-list.txt`. Each lock is a
  rules_jvm_external lock file that the Bazel build uses.
Pass predicate: for every module and every external coordinate of its deps-list (any scope but
  `system`, the project's own group `org.tzi.use` left out), some lock holds group:artifact at
  that version. Exit 0 on pass, 1 on fail with one line per coordinate no lock holds.
Broken variant: the single lock that the generator wrote from the TLA+ plugin's model. It holds
  junit-jupiter 5.11.4, and use-core tests with 5.7.0.
"""
import json, os, sys

have = set()
for lock in sys.argv[2:]:
    for ga, art in json.load(open(lock)).get("artifacts", {}).items():
        have.add(f"{ga}:{art.get('version')}")
miss, total = [], 0
for mod in sorted(os.listdir(sys.argv[1])):
    f = os.path.join(sys.argv[1], mod, "deps-list.txt")
    if not os.path.exists(f):
        continue
    for line in open(f):
        p = line.split(" -- ")[0].strip().split(":")
        if len(p) < 5 or p[0] == "org.tzi.use" or p[-1].split()[0] == "system":
            continue
        total += 1
        if f"{p[0]}:{p[1]}:{p[-2]}" not in have:
            miss.append(f"{mod}: {p[0]}:{p[1]}:{p[-2]} ({p[-1].split()[0]})")
for m in miss[:30]:
    print("NO LOCK HOLDS " + m)
print(f"coordinates: {total}; held by no lock: {len(miss)}")
print("PASS" if not miss else "FAIL")
sys.exit(0 if not miss else 1)
