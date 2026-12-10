#!/usr/bin/env python3
"""Usage: fill-rows.py <strace-rw output> < actions.tsv > actions.new.tsv
Fills reads and writes of the gate.sh, exec and plugin-skills rows from the windows that
strace-rw.py printed for `mvn -o -P checks -pl plugins/TlaPlugin/checks -am verify`."""
import re, sys
win, cur = {}, None
for line in open(sys.argv[1]):
    line = line.rstrip("\n")
    if line.startswith("== "):
        cur = line[3:]; win[cur] = {}
    elif cur and ": " in line:
        k, v = line.split(": ", 1); win[cur][k] = v
def fold(v):
    items = [i for i in v.split("; ") if i]
    # Fold the many case folders of one parent into the parent.
    seen, out = {}, []
    for i in items:
        p = "/".join(i.split("/")[:2]) if i.count("/") >= 2 and i.startswith(("ci/journeys", ".claude/skills")) else i
        if p not in seen:
            seen[p] = 1; out.append(p if p == i else p + "/*")
    return "; ".join(out) or "none in the worktree"
pick = lambda script, action: (
    "gate\\.sh\"" if script.endswith("gate.sh") else
    {"clear-shipped-classes": "gate\\.sh\"", "unzip-shipped-classes": "\"unzip\", \"-q\"",
     "compare-shipped-classes": "\"diff\", \"-r\""}.get(action) if script.endswith("checks/pom.xml") else
    f"{action}/+ci\\.sh\"" if script.endswith("plugin-skills.sh") else None)
rows = sys.stdin.read().splitlines()
print(rows[0]); h = rows[0].split("\t")
changed = 0
for r in rows[1:]:
    f = r.split("\t"); key = pick(f[h.index("script")], f[h.index("action")])
    if key in win:
        f[h.index("reads")] = "measured, strace window: " + fold(win[key].get("reads", ""))
        f[h.index("writes")] = "measured, strace window: " + fold(win[key].get("writes", ""))
        f[h.index("evidence")] += "; reads/writes: strace -f of mvn -o -P checks run, window " + key + (" (whole gate.sh, steps not separable without timestamps; includes rm of clear-shipped-classes)" if key.startswith("gate") else "")
        changed += 1
    print("\t".join(f))
print(f"filled {changed} rows", file=sys.stderr)
