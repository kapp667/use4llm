#!/usr/bin/env python3
"""Claim: the pin wrote every requested coordinate into the lock, fetched from a remote repository.

Usage: lock-complete.py <lock.json> <requested.txt>
  requested.txt holds one coordinate per line, group:artifact[:packaging[:classifier]]:version,
  as the Maven model requests it. The lock is a rules_jvm_external lock file (format v2 or v3).
Pass predicate: for every requested coordinate, the lock has `group:artifact` at that version,
  with a non-empty sha256 for its classifier (`jar` when there is none), and the lock's
  `repositories` map lists it under an https URL. Exit 0 on pass, 1 on fail with one line per
  missing coordinate.
Broken variant: a lock pinned while Maven Central answered HTTP 429, which exited 0 with 3 of the
  7 requested win jars. The check names the 6 requested coordinates the lock lacks.
"""
import json, sys

lock = json.load(open(sys.argv[1]))
arts = lock.get("artifacts", {})
listed = {}
for url, coords in lock.get("repositories", {}).items():
    for c in coords:
        listed.setdefault(c, []).append(url)
missing = []
reqs = [l.strip() for l in open(sys.argv[2]) if l.strip() and not l.startswith("#")]
for req in reqs:
    p = req.split(":")
    g, a, v = p[0], p[1], p[-1]
    cl = p[3] if len(p) == 5 else "jar"
    art = arts.get(f"{g}:{a}")
    key = f"{g}:{a}" if cl == "jar" else f"{g}:{a}:jar:{cl}"
    if art is None:
        missing.append(f"{req}: absent from the lock")
    elif art.get("version") != v:
        missing.append(f"{req}: the lock has version {art.get('version')}")
    elif not (art.get("shasums") or {}).get(cl):
        missing.append(f"{req}: no sha256 for classifier {cl}")
    elif not any(u.startswith("https://") for u in listed.get(key, [])):
        missing.append(f"{req}: no https repository lists {key}")
for m in missing:
    print("MISSING " + m)
print(f"{'FAIL' if missing else 'PASS'}: {len(reqs) - len(missing)} of {len(reqs)} requested coordinates pinned")
sys.exit(1 if missing else 0)
