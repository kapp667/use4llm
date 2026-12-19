"""Pairs (value of pc, verdict of firstA) of analysis/phase-s/run-u6.sh, one per line, sorted and unique.

  project.py tlc <TLC output>  the pairs <<pc, verdict>> that ShowPc prints with PrintT, one per
                               distinct state, or the values of pc alone that the judge prints. TLC
                               prints a function on 1..n as a sequence <<"a", "b">> and any other
                               function as (1 :> "a" @@ 2 :> "b"), so both forms are read
  project.py use <USE output>  each `-> Map{...}` of `? s.pc` with the `-> true/false` of the next query
"""
import re
import sys


def norm(pairs):
    return ",".join("%d=%s" % kv for kv in sorted((int(k), v) for k, v in pairs))


def tlc(text):
    rows = set()
    for line in text.splitlines():
        line = line.strip()
        if not line.startswith(("<<", "(")) or "distinct" in line:
            continue
        verdict = re.search(r"(TRUE|FALSE)>>$", line)
        body = line[:verdict.start()] if verdict else line
        if ":>" in body:
            pc = norm(re.findall(r'(-?\d+) :> "([^"]*)"', body))
        else:
            pc = norm((i + 1, v) for i, v in enumerate(re.findall(r'"([^"]*)"', body)))
        rows.add(pc + (" " + verdict.group(1).lower() if verdict else ""))
    return rows


def use(text):
    found = re.findall(r"^-> Map\{(.*)\} : Map\(Integer, String\)\n.*\n-> (true|false) : Boolean$", text, re.M)
    return {norm(re.findall(r"(-?\d+) \|-> '([^']*)'", m)) + " " + v for m, v in found}


if __name__ == "__main__":
    rows = {"tlc": tlc, "use": use}[sys.argv[1]](open(sys.argv[2], encoding="utf-8", errors="replace").read())
    print("\n".join(sorted(rows)))
