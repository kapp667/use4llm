#!/usr/bin/env python3
"""Claim: a dependency that a module declares with scope `provided` reaches no downstream module's
classpath, as in Maven.

Usage: provided-leak.py <upstream deps-list.txt> <downstream classpath.txt>
  deps-list.txt is the output of `mvn dependency:list` for the upstream module. classpath.txt
  holds one coordinate per line, group:artifact[:classifier]:version, as the downstream module's
  compile or test classpath has it (from `bazel aquery` of its Javac action at W7, or from the
  downstream module's own dependency:list on the Maven base).
Pass predicate: no coordinate of the downstream classpath is a `provided` coordinate of the
  upstream module that the downstream module does not itself declare. Exit 0 on pass, 1 on fail.
Broken variant: the compile classpath that the generated Bazel build gave the TLA+ plugin, which
  holds use-gui's provided Lombok and org.eclipse.jdt.annotation.
"""
import re, sys

def coords(path, scope=None):
    out = set()
    for line in open(path):
        p = line.split(" -- ")[0].strip().split(":")
        if len(p) >= 5:
            g, a, v, s = p[0], p[1], p[-2], p[-1].split()[0]
            cl = p[3] if len(p) == 6 else ""
            if scope is None or s == scope:
                out.add(":".join([g, a] + ([cl] if cl else []) + [v]))
        elif len(p) in (3, 4) and scope is None:
            out.add(":".join(p))
    return out

provided = coords(sys.argv[1], "provided")
down = coords(sys.argv[2])
own = coords(sys.argv[3]) if len(sys.argv) > 3 else set()
leaks = sorted((provided & down) - own)
for l in leaks:
    print("LEAK " + l)
print(f"upstream provided: {len(provided)}; downstream classpath: {len(down)}; leaks: {len(leaks)}")
print("PASS" if not leaks else "FAIL")
sys.exit(0 if not leaks else 1)
