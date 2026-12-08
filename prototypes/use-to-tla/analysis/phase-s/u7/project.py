"""Rows (pc p1, pc p2, n, free, enabled p1, enabled p2) of analysis/phase-s/run-u7.sh, one per line, sorted.

  project.py tlc <TLC output>  the tuples a Show invariant prints with PrintT, one per distinct state
  project.py use <USE output>  after each `step` list, the labels it gives and the tuple of oclIsEnabled() values
  project.py table             the 9 rows of the judge's table (spec section 2)
"""
import re
import sys

TABLE = """Acq Acq 0 T T T
Crit Acq 0 F T F
Acq Crit 0 F F T
Rel Acq 9 F T F
Acq Rel 9 F F T
Done Acq 9 T F T
Acq Done 9 T T F
Done Crit 9 F F F
Crit Done 9 F F F"""

def b(v):
    return {"TRUE": "T", "FALSE": "F", "true": "T", "false": "F"}[v]

def pc(v):
    v = v.strip('"')
    return "Done" if v == "done" else v

def tlc(text):
    rows = set()
    for m in re.finditer(r'^<<(.*)>>$', text, re.M):
        f = [x.strip() for x in m.group(1).split(",")]
        rows.add(" ".join([pc(f[0]), pc(f[1]), f[2], b(f[3]), b(f[4]), b(f[5])]))
    return rows

def use(text):
    rows, at = set(), {}
    for line in text.splitlines():
        m = re.match(r'Process (W[12]) (?:at label (\w+)|(is done)|(blocked at await self\.l\.free))\.', line)
        if m:  # this toy's only head await is Acq's, so a blocked process stands at Acq
            at[m.group(1)] = m.group(2) or ("Done" if m.group(3) else "Acq")
        m = re.search(r'-> Tuple\{p1=(\w+),p2=(\w+),n=(\d+),free=(\w+)\}', line)
        if m:
            rows.add(" ".join([at["W1"], at["W2"], m.group(3), b(m.group(4)), b(m.group(1)), b(m.group(2))]))
    return rows

mode = sys.argv[1]
rows = set(TABLE.splitlines()) if mode == "table" else {"tlc": tlc, "use": use}[mode](open(sys.argv[2]).read())
print("\n".join(sorted(rows)))
