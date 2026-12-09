"""Values of the Map attribute pc of analysis/phase-s/run-u5.sh, one per line as k=v,k=v, sorted and unique.

  project.py tlc <TLC output>  the values a Show invariant prints with PrintT, one per distinct state;
                               TLC prints a function on 1..n as a sequence <<"a", "b">> and any other
                               function as (1 :> "a" @@ 3 :> "b"), so both forms are read
  project.py use <USE output>  the values `? s.pc` prints, Map{1 |-> 'a', 2 |-> 'b'}
"""
import re
import sys


def norm(pairs):
    return ",".join("%d=%s" % kv for kv in sorted((int(k), v) for k, v in pairs))


def tlc(text):
    rows = set()
    for line in text.splitlines():
        line = line.strip()
        if line.startswith("<<") and line.endswith(">>"):
            vals = re.findall(r'"([^"]*)"', line)
            rows.add(norm((i + 1, v) for i, v in enumerate(vals)))
        elif ":>" in line and not line.startswith("/\\"):
            rows.add(norm(re.findall(r'(-?\d+) :> "([^"]*)"', line)))
    return rows


def use(text):
    return {norm(re.findall(r"(-?\d+) \|-> '([^']*)'", m.group(1)))
            for m in re.finditer(r"^-> Map\{(.*)\} : Map\(Integer, String\)$", text, re.M)}


if __name__ == "__main__":
    rows = {"tlc": tlc, "use": use}[sys.argv[1]](open(sys.argv[2], encoding="utf-8", errors="replace").read())
    print("\n".join(sorted(rows)))
