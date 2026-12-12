#!/usr/bin/env python3
"""One <script>.dot per script of actions-spec.tsv with more than three actions: actions in run order,
and a dashed edge for each hidden dependency that names a file another action writes.
Usage: mkdot.py <folder>"""
import collections, os, re, sys
top = sys.argv[1]
by = collections.OrderedDict()
for l in open(os.path.join(top, "actions-spec.tsv")):
    f = l.rstrip("\n").split("\t")
    by.setdefault(f[0], []).append(f)
HIDDEN = [("probe", "probe_check", "out/probe"), ("gate:junit", "claims", "claims.txt"), ("jar", "compare-shipped-classes", "target/gate/main"),
          ("unzip-shipped-classes", "compare-shipped-classes", "target/shipped"), ("probe", "s1", "USE_FORK target jars (first mvn)")]
for script, acts in by.items():
    if len(acts) <= 3:
        continue
    name = os.path.basename(script).replace(".", "_")
    out = [f'digraph "{script}" {{', "  rankdir=LR; node [shape=box,fontsize=10];"]
    for a, b in zip(acts, acts[1:]):
        out.append(f'  "{a[1]}" -> "{b[1]}" [label="then"];')
    for a in acts:
        out.append(f'  "{a[1]}" [label="{a[1]}\\n{a[5]}"];')
    names = {a[1] for a in acts}
    for x, y, why in HIDDEN:
        x = x.split(":")[-1]
        if x in names and y in names:
            out.append(f'  "{x}" -> "{y}" [style=dashed,label="{why}"];')
    out.append("}")
    open(os.path.join(top, os.path.basename(script) + ".dot"), "w").write("\n".join(out) + "\n")
    print(os.path.basename(script) + ".dot", len(acts))
