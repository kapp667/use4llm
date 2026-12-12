"""Rows of the failing variant fail.use, one per distinct state, sorted:
pc of p1, pc of p2, n, free, oclIsEnabled() of p1 and p2, then the verdicts of SomeoneCanMove and NoStuck (T holds, F fails).

  fproj.py tlc <TLC output>    the tuples ShowEnabled prints: the state, then the values of EnP1, EnP2, SomeoneCanMove, NoStuck
  fproj.py use <USE output>    the step list, the oclIsEnabled() tuple and the verdicts of check, state after state
  fproj.py judge <TLC output>  the judge LockFail.tla: ENABLED of each process, SomeoneCanMove as their disjunction
For USE, the verdict of EnP1 and EnP2 must equal the enabled value of that process, or the projection fails.
"""
import re
import sys

def b(v):
    return {"TRUE": "T", "FALSE": "F", "true": "T", "false": "F", "OK": "T", "FAILED": "F"}[v]

def tuples(text):
    for m in re.finditer(r'^<<(.*)>>$', text, re.M):
        yield [x.strip().strip('"') for x in m.group(1).split(",")]

def tlc(text):
    return {" ".join(f[:3] + [b(x) for x in f[3:]]) for f in tuples(text)}

def judge(text):
    rows = set()
    for f in tuples(text):
        e1, e2 = b(f[4]), b(f[5])
        rows.add(" ".join(f[:3] + [b(f[3]), e1, e2, "T" if "T" in (e1, e2) else "F", "T"]))
    return rows

def use(text):
    rows, at, cur, ver = set(), {}, None, {}
    for line in text.splitlines():
        m = re.match(r'Process (W[12]) (?:at label (\w+)|(is done)|(blocked at await self\.l\.free))\.', line)
        if m:
            at[m.group(1)] = m.group(2) or ("Done" if m.group(3) else "Acq")
        m = re.search(r'-> Tuple\{p1=(\w+),p2=(\w+),n=(\d+),free=(\w+)\}', line)
        if m:
            cur = [at["W1"], at["W2"], m.group(3), b(m.group(4)), b(m.group(1)), b(m.group(2))]
            ver = {}
        m = re.search(r"checking invariant \(\d+\) `Lock::(\w+)': (OK|FAILED)", line)
        if m:
            ver[m.group(1)] = b(m.group(2))
            if len(ver) == 4:
                assert (ver["EnP1"], ver["EnP2"]) == (cur[4], cur[5]), (cur, ver)
                rows.add(" ".join(cur + [ver["SomeoneCanMove"], ver["NoStuck"]]))
    return rows

rows = {"tlc": tlc, "use": use, "judge": judge}[sys.argv[1]](open(sys.argv[2]).read())
print("\n".join(sorted(rows)))
