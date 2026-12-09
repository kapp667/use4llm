# states.py: checks that each USE state of claims/lock.cmd and claims/race.cmd is a TLC state of the probe.
# A row: pc of each process, the procedure on top of its stack ("" when none), n, and free (Proc only).
import re, sys
def load(m):
    out = []
    for s in open(m + ".dump").read().split("State ")[1:]:
        pc = dict(re.findall(r'(p\d) \|-> "(\w+)"', re.search(r"pc = \[(.*?)\]", s).group(1)))
        st = re.search(r"/\\ stack = (.*?)(?:\n/\\ |$)", s, re.S).group(1).split("p2 |->")
        top = [re.findall(r'procedure \|-> "(\w+)"', x)[:1] for x in st]
        n = int(re.search(r"/\\ n = (\d+)", s).group(1))
        free = re.search(r"/\\ free = (\w+)", s)
        out.append((pc["p1"], pc["p2"], (top[0] or [""])[0], (top[1] or [""])[0], n, free.group(1) if free else None))
    return out
rows = {"Proc": [
    ("Start","Start","","",0,"TRUE"), ("Acq","Start","acquire","",0,"TRUE"), ("Crit","Start","","",0,"FALSE"),
    ("Crit","Acq","","acquire",0,"FALSE"), ("Read","Acq","add","acquire",0,"FALSE"), ("Write","Acq","add","acquire",0,"FALSE"),
    ("Leave","Acq","","acquire",1,"FALSE"), ("Rel","Acq","release","acquire",1,"FALSE"), ("Done","Acq","","acquire",1,"TRUE"),
    ("Done","Crit","","",1,"FALSE"), ("Done","Read","","add",1,"FALSE"), ("Done","Write","","add",1,"FALSE"),
    ("Done","Leave","","",2,"FALSE"), ("Done","Rel","","release",2,"FALSE"), ("Done","Done","","",2,"TRUE")],
  "ProcRace": [
    ("Start","Start","","",0,None), ("Read","Start","add","",0,None), ("Read","Read","add","add",0,None),
    ("Write","Read","add","add",0,None), ("Write","Write","add","add",0,None), ("Done","Write","","add",1,None),
    ("Done","Done","","",1,None)]}
bad = 0
for m, rs in rows.items():
    states = set(load(m))
    for r in rs:
        if r not in states:
            bad += 1; print("MISSING", m, r)
    print(m, len(rs), "rows,", len(states), "TLC states")
both = [s for s in load("Proc") if s[0] == s[1] == "Done"]
print("Proc both done:", both)
sys.exit(bad)
