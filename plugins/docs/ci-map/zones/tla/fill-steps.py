#!/usr/bin/env python3
"""Usage: fill-steps.py <step>... < actions.tsv > actions.new.tsv
Fills reads and writes of the tla-ci.sh step rows from runs/<step>.strace, made by trace-step.sh.
Worktree paths are relative to wt/; the step's own output folder is shown as $out/... (runs/<step>/out)."""
import os, re, subprocess, sys

here = os.path.dirname(os.path.abspath(__file__))


def rw(step, prefix):
    out = subprocess.run([sys.executable, f"{here}/strace-rw.py", f"{here}/runs/{step}.strace", f"{here}/{prefix}/", "."],
                         capture_output=True, text=True, check=True).stdout
    d = dict(line.split(": ", 1) for line in out.splitlines() if ": " in line)
    return [i for i in d.get("reads", "").split("; ") if i], [i for i in d.get("writes", "").split("; ") if i]


def fold(items, depth):
    items = [re.sub(r"^(new|old)-[^/]+", r"\1-*", re.sub(r"jartmp\d+\.tmp", "jartmp*.tmp", i)) for i in items]
    return sorted({"/".join(i.split("/")[:depth]) + ("/..." if i.count("/") >= depth else "") for i in items})


rows = sys.stdin.read().splitlines()
h = rows[0].split("\t")
print(rows[0])
for r in rows[1:]:
    f = r.split("\t")
    s = f[h.index("action")]
    if f[h.index("script")].endswith("tla-ci.sh") and s in sys.argv[1:]:
        wr, ww = rw(s, "wt")
        _, ow = rw(s, "runs")
        own = fold([w.split("/", 2)[2] for w in ow if w.startswith(s + "/out/")], 1)
        f[h.index("reads")] = "measured, strace of the step: " + "; ".join(fold(wr, 3))
        f[h.index("writes")] = "measured, strace of the step: " + "; ".join(fold(ww, 3) + ["$out/" + p for p in own])
        f[h.index("evidence")] += (f"; reads/writes: runs/{s}.strace by trace-step.sh (filtered: reads of source"
                                   " extensions, all writes), folded by fill-steps.py")
    print("\t".join(f))
