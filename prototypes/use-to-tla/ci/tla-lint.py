#!/usr/bin/env python3
"""Fail TLC configurations and TLC logs whose result cannot be trusted.

Usage: python3 -I tla-lint.py cfg <file or dir>...   (a dir is searched for *.cfg)
       python3 -I tla-lint.py log <TLC output file>...

cfg: a PROPERTY or PROPERTIES next to a CONSTRAINT, ACTION_CONSTRAINT, SYMMETRY or VIEW fails.
     Those options cut or merge states, so TLC can pass a temporal property that does not hold.
log: a log that says "No error has been found" fails when it reports 0 initial states or
     0 distinct states, or when it lacks either count. TLC exits 0 on such a run.
Prints one FAIL line per bad file and one summary line. Exits 1 when any file fails.
"""
import os, re, sys

TEMPORAL = {"PROPERTY", "PROPERTIES"}
UNSOUND = {"CONSTRAINT", "CONSTRAINTS", "ACTION_CONSTRAINT", "ACTION_CONSTRAINTS", "SYMMETRY", "VIEW"}
KEYWORDS = TEMPORAL | UNSOUND | {"CONSTANT", "CONSTANTS", "INIT", "NEXT", "SPECIFICATION",
                                 "INVARIANT", "INVARIANTS", "CHECK_DEADLOCK", "POSTCONDITION", "ALIAS"}


def cfg_problem(text):
    text = re.sub(r"\(\*.*?\*\)", " ", text, flags=re.S)
    text = re.sub(r"\\\*.*", " ", text)
    used, current = set(), None
    for tok in re.findall(r"[A-Za-z_][A-Za-z0-9_]*|\S", text):
        if tok in KEYWORDS:
            current = tok
        elif current:
            used.add(current)
    if used & TEMPORAL and used & UNSOUND:
        return f"{'/'.join(sorted(used & TEMPORAL))} with {', '.join(sorted(used & UNSOUND))}"
    return None


def log_problem(text):
    if "No error has been found" not in text:
        return None
    init = re.findall(r"Finished computing initial states: ([\d,]+) distinct states? generated", text)
    found = re.findall(r"([\d,]+) distinct states? found", text)
    if not init or not found:
        return "no error reported, but the log lacks the initial or the distinct state count"
    n_init, n_found = (int(x[-1].replace(",", "")) for x in (init, found))
    if n_init == 0 or n_found == 0:
        return f"no error reported over {n_init} initial and {n_found} distinct states"
    return None


def files(mode, args):
    for a in args:
        if mode == "cfg" and os.path.isdir(a):
            for root, _, names in sorted(os.walk(a)):
                yield from (os.path.join(root, n) for n in sorted(names) if n.endswith(".cfg"))
        else:
            yield a


def main():
    if len(sys.argv) < 3 or sys.argv[1] not in ("cfg", "log"):
        sys.exit(__doc__)
    mode, check = sys.argv[1], (cfg_problem if sys.argv[1] == "cfg" else log_problem)
    n = bad = 0
    for path in files(mode, sys.argv[2:]):
        n += 1
        with open(path, encoding="utf-8", errors="replace") as f:
            problem = check(f.read())
        if problem:
            bad += 1
            print(f"FAIL {path}: {problem}")
    print(f"tla-lint {mode}: {n} file(s), {bad} failed")
    sys.exit(1 if bad or n == 0 else 0)


if __name__ == "__main__":
    main()
