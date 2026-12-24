"""b-2 judge: the query operators the plugin generates for probe-query.use against USE's evaluator, per reachable state.

Usage: python3 b2_query.py <use_home> <tlc_jar> <probe-query.use> <work> [mutant]
TLC runs the generated spec with its invariants replaced by Row, which prints <<n, fact(3), twice(2), fact(n)>> of
the object in each reachable state that has one. USE runs every step operation from each state it reaches (a
breadth-first search through the shell) and evaluates the same four values. The row sets must be equal, and TLC
must report 6 distinct states. With "mutant", the base case of C_fact gives 0: the rows must differ while TLC runs clean.
"""
import os
import re
import subprocess
import sys

use_home, tlc, model, work = sys.argv[1:5]
mutant = len(sys.argv) > 5
os.makedirs(work, exist_ok=True)
java = ["java", "-jar", use_home + "/lib/use-gui.jar", "-H=" + use_home, "-nogui", "-nr"]
STEPS = ["op_use_recursive", "op_use_query", "op_empty_body", "op_guarded"]
VALUES = "? Sequence{c.n, c.fact(3), c.twice(2), c.fact(c.n)}\n"


def use_state(path):
    """The values in the state reached by the calls in path, or None when the last call fails its precondition."""
    cmd = ["!create c : C"] + [f"!c.{p}()" for p in path]
    open(work + "/b2.cmd", "w").write("\n".join(cmd) + "\n" + VALUES)
    out = subprocess.run(java + [model, work + "/b2.cmd"], stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=120).stdout
    if "precondition" in out.lower() and "false" in out.lower():
        return None
    m = re.search(r"-> Sequence\{([^}]*)\}", out)
    return tuple(x.strip() for x in m.group(1).split(","))


use_rows, frontier, seen_n = set(), [[]], set()
while frontier:
    path = frontier.pop(0)
    row = use_state(path)
    if row is None or row[0] in seen_n:
        continue
    seen_n.add(row[0])
    use_rows.add(row)
    frontier += [path + [s] for s in STEPS]

open(work + "/gen.cmd", "w").write("tla out\n")
subprocess.run(java + [model, work + "/gen.cmd"], cwd=work, stdin=subprocess.DEVNULL, capture_output=True, timeout=120)
tla = open(work + "/out/QueryProbe.tla").read()
if mutant:
    tla = re.sub(r"(C_fact\(self, p__k\) == .*?) THEN 1 ELSE", r"\1 THEN 0 ELSE", tla)
row = "Row == \\A o \\in C : PrintT(<<C_n[o], C_fact(o, 3), C_twice(o, 2), C_fact(o, C_n[o])>>)\n"
tla = tla.replace("\n====", "\n" + row + "====")
os.makedirs(work + "/tlc", exist_ok=True)
open(work + "/tlc/QueryProbe.tla", "w").write(tla)
cfg = [ln for ln in open(work + "/out/QueryProbe.cfg").read().splitlines() if not ln.startswith("INVARIANT")]
open(work + "/tlc/QueryProbe.cfg", "w").write("\n".join(cfg + ["INVARIANT Row"]) + "\n")
try:
    run = subprocess.run(["java", "-XX:+UseParallelGC", "-cp", tlc, "tlc2.TLC", "-metadir", work + "/tlc/meta", "-config", "QueryProbe.cfg",
                          "QueryProbe.tla"], cwd=work + "/tlc", stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=120).stdout
except subprocess.TimeoutExpired:
    run = "timeout"
tlc_rows = {tuple(x.strip() for x in m.group(1).split(",")) for m in re.finditer(r"^<<([^<>]*)>>$", run, re.M)}
states = re.search(r"(\d+) distinct states found", run)
ok_run = "No error has been found" in run
print(f"use rows {sorted(use_rows)}")
print(f"tlc rows {sorted(tlc_rows)}")
print(f"tlc ok {ok_run}, distinct states {states.group(1) if states else '?'}")
ok = ok_run and use_rows == tlc_rows and states and states.group(1) == "6"
print("PASS" if ok else "FAIL")
sys.exit(0 if ok else 1)
