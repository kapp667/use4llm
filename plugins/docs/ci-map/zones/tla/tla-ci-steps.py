#!/usr/bin/env python3
"""Usage: tla-ci-steps.py <worktree> <warm job log> <cold job log> > tla-ci-steps.tsv
One row per `step` of prototypes/use-to-tla/ci/tla-ci.sh: the command it runs and the
`PASS <name> (N s)` time of each CI log."""
import re, sys
wt, warm, cold = sys.argv[1:4]
src = open(f"{wt}/prototypes/use-to-tla/ci/tla-ci.sh").read().replace("\\\n", " ")
def times(p):
    return {m[1]: m[2] for m in re.finditer(r"PASS (\S+) \((\d+) s\)", open(p, errors="replace").read())}
w, c = times(warm), times(cold)
print("step\tline\tcommand\tci_warm_s\tci_cold_s\tevidence")
for n, line in enumerate(src.splitlines(), 1):
    m = re.match(r'\s*step (\S+) (.*)', line)
    if not m:
        continue
    names = [f"s{i}" for i in range(1, 7)] if m[1] == '"s$n"' else [m[1]]
    for name in names:
        cmd = " ".join(m[2].split()).replace("$n", name[1:]) if m[1] == '"s$n"' else " ".join(m[2].split())
        print(f"{name}\t{n}\t{cmd}\t{w.get(name, '')}\t{c.get(name, '')}\tmeasured: tla-ci.sh step line; CI PASS lines")
