#!/usr/bin/env python3
"""Checks that the value TLC computes for an expression of the generated TLA+ is the value USE computes.

Usage: python3 -I expr_check.py <USE home> <plugin jar> <tla2tools.jar> [--jobs N] [--keep DIR] [--only TYPE] [--count]

The check generates every expression of the grammar below (depth 2 or less) and puts each one in a query
operation of a small model: one object whose Integer attribute `n` runs from -3 to 3 through `inc`, and a Boolean
attribute `p` that `inc` sets. Per model (a chunk of at most CHUNK queries), one USE run prints the value of every
query in each of the seven states, and one TLC run prints the value of the generated operator of every query in the
same states. The check passes when both runs print the same value for every query in every state. SKILL.md has the
grammar and the scope.
"""
import argparse
import os
import re
import shutil
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor
from typing import NamedTuple

CHUNK = 600
STATES = range(-3, 4)
TYPES = {"I": "Integer", "B": "Boolean", "S": "String", "Z": "Set(Integer)"}

# Operands with no operation of the grammar in them: constants in -3..3, the two attributes, literals and ranges.
LEAVES = {
    "I": ["self.n", "(-3)", "2"],
    "B": ["true", "self.p"],
    "S": ["''", "'a'", "'ab'"],
    "Z": ["Set{1, 2}", "Set{-1, self.n}", "Set{self.n..2}"],
}
# The bodies of the iterators. A body is part of its operation, so an iterator over a leaf has depth 1.
PREDICATES = ["x > 0", "x <= self.n", "x.mod(2) = 0", "x * x > 2"]
MAPPERS = ["x + 1", "x * x", "-x", "x div 2"]


class Template(NamedTuple):
    result: str
    args: tuple
    fmt: str
    nests: bool  # whether an expression of this template may be an operand of another operation


def templates():
    t = []

    def add(result, args, fmt, nests):
        t.append(Template(result, tuple(args), fmt, nests))

    for op in ["+", "-", "*", "div"]:
        add("I", "II", "({0} " + op + " {1})", True)
    add("I", "II", "(({0}).mod({1}))", True)
    add("I", "I", "(-({0}))", True)
    add("I", "S", "(({0}).size())", False)
    add("I", "Z", "({0}->size())", False)
    add("I", "ZI", "({0}->count({1}))", False)
    add("I", "BII", "(if {0} then {1} else {2} endif)", False)
    for op in ["<", "<=", ">", ">=", "=", "<>"]:
        add("B", "II", "({0} " + op + " {1})", False)
    for op in ["and", "or", "xor", "implies", "=", "<>"]:
        add("B", "BB", "({0} " + op + " {1})", True)
    add("B", "B", "(not {0})", True)
    for op in ["=", "<>"]:
        add("B", "SS", "({0} " + op + " {1})", False)
    add("B", "ZZ", "({0} = {1})", False)
    add("B", "ZZ", "({0}->includesAll({1}))", False)
    add("B", "ZI", "({0}->includes({1}))", False)
    add("B", "ZI", "({0}->excludes({1}))", False)
    add("B", "Z", "({0}->isEmpty())", False)
    add("B", "Z", "({0}->notEmpty())", False)
    for p in PREDICATES:
        add("B", "Z", "({0}->exists(x | " + p + "))", False)
        add("B", "Z", "({0}->forAll(x | " + p + "))", False)
        add("Z", "Z", "({0}->select(x | " + p + "))", True)
        add("Z", "Z", "({0}->reject(x | " + p + "))", True)
    for m in MAPPERS:
        add("Z", "Z", "({0}->collect(x | " + m + ")->asSet())", True)
    for op in ["union", "intersection"]:
        add("Z", "ZZ", "({0}->" + op + "({1}))", True)
    add("Z", "ZZ", "({0} - {1})", True)
    add("S", "SS", "(({0}).concat({1}))", True)
    return t


def expressions():
    """Every expression of depth 2 or less, as (type, text) with no repeat, in a fixed order."""
    tpl = templates()
    leaves = {k: list(v) for k, v in LEAVES.items()}
    depth1 = {k: [] for k in TYPES}
    for t in tpl:
        for args in _product([leaves[a] for a in t.args]):
            depth1[t.result].append(t.fmt.format(*args))
    nestable = {k: [] for k in TYPES}
    for t in tpl:
        if t.nests:
            for args in _product([leaves[a] for a in t.args]):
                nestable[t.result].append(t.fmt.format(*args))
    depth2 = {k: [] for k in TYPES}
    for t in tpl:
        for slot in range(len(t.args)):
            pools = [leaves[a] if i != slot else nestable[a] for i, a in enumerate(t.args)]
            for args in _product(pools):
                depth2[t.result].append(t.fmt.format(*args))
    out = []
    for k in TYPES:
        seen = set()
        for e in depth1[k] + depth2[k]:
            if e not in seen:
                seen.add(e)
                out.append((k, e))
    return out


def _product(pools):
    if not pools:
        yield ()
        return
    head, rest = pools[0], pools[1:]
    for h in head:
        for r in _product(rest):
            yield (h,) + r


def chunks(exprs, only=None):
    result = []
    for k in TYPES:
        if only and only != k:
            continue
        mine = [e for t, e in exprs if t == k]
        for i in range(0, len(mine), CHUNK):
            result.append((k, len(result), mine[i:i + CHUNK]))
    return result


def model_text(name, kind, exprs):
    ops = "\n".join(f"  q{i}() : {TYPES[kind]} = {e}" for i, e in enumerate(exprs))
    calls = "\n".join(f"  inv c{i}: self.q{i}() = self.q{i}() or true" for i in range(len(exprs)))
    return f"""@tla(invariants="every-state")
model {name}

@tla(objects="1", step="new")
class C
attributes
  n : Integer init: -3
  p : Boolean init: false
operations
{ops}
  @tla(step="call")
  inc()
  begin
    self.n := self.n + 1;
    self.p := self.n >= 0
  end
  pre below: self.n < 3
end

constraints
context C
{calls}
"""


def scratch_home(use_home, plugin_jar, work, tag):
    home = os.path.join(work, f"home-{tag}")
    os.makedirs(os.path.join(home, "lib", "plugins"))
    for entry in os.listdir(use_home):
        if entry != "lib":
            os.symlink(os.path.join(use_home, entry), os.path.join(home, entry))
    for entry in os.listdir(os.path.join(use_home, "lib")):
        if entry != "plugins":
            os.symlink(os.path.join(use_home, "lib", entry), os.path.join(home, "lib", entry))
    os.symlink(plugin_jar, os.path.join(home, "lib", "plugins", "TlaPlugin.jar"))
    return home


def run_use(home, model_file, cmd_file, folder):
    """The shell's standard output and error as one stream. The script has no `exit` line."""
    r = subprocess.run(["java", "-jar", os.path.join(home, "lib", "use-gui.jar"), f"-H={home}", "-nogui", "-nr",
                        model_file, cmd_file], cwd=folder, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                       stderr=subprocess.STDOUT, text=True, timeout=900)
    return r.stdout


def element(text):
    text = text.strip()
    if text in ("null", "Undef"):
        return "U"
    if text in ("true", "TRUE"):
        return "T"
    if text in ("false", "FALSE"):
        return "F"
    if len(text) >= 2 and text[0] in "'\"" and text[-1] == text[0]:
        return "s:" + text[1:-1]
    return text


def canonical(text):
    """One spelling for a value of USE or of TLC: a set is its sorted elements."""
    text = text.strip()
    m = re.fullmatch(r"(-?\d+)\.\.(-?\d+)", text)
    if m:  # TLC prints a set of consecutive integers as an interval
        return canonical("{" + ",".join(str(i) for i in range(int(m.group(1)), int(m.group(2)) + 1)) + "}")
    m = re.fullmatch(r"(?:Set|Bag)?\{(.*)\}", text)
    if m:
        body = m.group(1).strip()
        elems = [element(x) for x in body.split(",")] if body else []
        return "{" + ",".join(sorted(set(elems), key=lambda s: (s == "U", len(s), s))) + "}"
    return element(text)


def use_values(output, n_queries):
    """The values of the queries by (state index, query index), and the lines that are not a value."""
    values = [canonical(m.group(1)) for m in re.finditer(r"^-> (.*) : \S+$", output, re.M)]
    problems = [ln for ln in output.splitlines() if ln.startswith("Error") or "rror:" in ln]
    return values, problems


def run_chunk(home, tlc_jar, folder, kind, idx, exprs):
    name = f"Expr{idx}"
    os.makedirs(folder, exist_ok=True)
    model = os.path.join(folder, name + ".use")
    with open(model, "w", encoding="utf-8") as fh:
        fh.write(model_text(name, kind, exprs))
    n = len(exprs)
    cmds = ["!create c : C"]
    for s in STATES:
        cmds += [f"? c.q{i}()" for i in range(n)]
        if s != STATES[-1]:
            cmds.append("!c.inc()")
    with open(os.path.join(folder, "use.cmd"), "w", encoding="utf-8") as fh:
        fh.write("\n".join(cmds) + "\n")
    with open(os.path.join(folder, "gen.cmd"), "w", encoding="utf-8") as fh:
        fh.write("tla out\n")
    gen = run_use(home, model, os.path.join(folder, "gen.cmd"), folder)
    findings = []
    if not os.path.exists(os.path.join(folder, "out", name + ".tla")):
        refusals = [ln for ln in gen.splitlines() if "Error" in ln]
        return [f"{name}: the plugin wrote no spec: {' | '.join(refusals[:3]) or gen[-300:]}"], 0
    use_out = run_use(home, model, os.path.join(folder, "use.cmd"), folder)
    got, problems = use_values(use_out, n)
    if problems or len(got) != n * len(STATES):
        findings.append(f"{name}: USE printed {len(got)} values for {n * len(STATES)} queries: {' | '.join(problems[:3])}")
        return findings, 0
    tla = open(os.path.join(folder, "out", name + ".tla"), encoding="utf-8").read()
    rows = []
    for i in range(n):
        m = re.search(rf"^C_q{i}\(self((?:, v__\w+)*)\) ==", tla, re.M)
        if not m:
            findings.append(f"{name}: no operator C_q{i} in the generated spec")
            return findings, 0
        args = "".join(", " + a.strip()[3:] for a in m.group(1).split(",")[1:])
        rows.append(f'PrintT(<<C_n[C_1], "q{i}", C_q{i}(C_1{args})>>)')
    groups = [rows[i:i + 25] for i in range(0, n, 25)]
    row = "".join(f"Row{g} == " + " /\\ ".join(rows_) + "\n" for g, rows_ in enumerate(groups))
    row += "Row == (C = {}) \\/ (" + " /\\ ".join(f"Row{g}" for g in range(len(groups))) + ")\n"
    tla = tla.replace("\n====", "\n" + row + "====")
    os.makedirs(os.path.join(folder, "tlc"), exist_ok=True)
    with open(os.path.join(folder, "tlc", name + ".tla"), "w", encoding="utf-8") as fh:
        fh.write(tla)
    cfg = open(os.path.join(folder, "out", name + ".cfg"), encoding="utf-8").read()
    cfg = re.sub(r"^INVARIANT .*\n", "", cfg, flags=re.M) + "INVARIANT Row\n"
    with open(os.path.join(folder, "tlc", name + ".cfg"), "w", encoding="utf-8") as fh:
        fh.write(cfg)
    run = subprocess.run(["java", "-XX:+UseParallelGC", f"-Djava.io.tmpdir={folder}", "-cp", tlc_jar, "tlc2.TLC", "-workers", "1",
                          "-metadir", os.path.join(folder, "tlc", "meta"), "-config", name + ".cfg", name + ".tla"],
                         cwd=os.path.join(folder, "tlc"), stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                         stderr=subprocess.STDOUT, text=True, timeout=900)
    if "No error has been found" not in run.stdout:
        findings.append(f"{name}: TLC did not finish clean: {run.stdout[-400:]!r}")
        return findings, 0
    seen = {}
    for m in re.finditer(r'^<<(-?\d+), "q(\d+)", (.*)>>$', run.stdout, re.M):
        seen[(int(m.group(1)), int(m.group(2)))] = canonical(m.group(3))
    count = 0
    for si, s in enumerate(STATES):
        for i in range(n):
            u, t = got[si * n + i], seen.get((s, i))
            count += 1
            if t is None:
                findings.append(f"{name} q{i} n={s}: TLC printed no value, USE gives {u}  [{exprs[i]}]")
            elif u != t:
                findings.append(f"{name} q{i} n={s}: USE {u}, TLC {t}  [{exprs[i]}]")
    return findings, count


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("use_home")
    ap.add_argument("plugin_jar")
    ap.add_argument("tlc_jar")
    ap.add_argument("--jobs", type=int, default=2)
    ap.add_argument("--keep")
    ap.add_argument("--only", choices=sorted(TYPES))
    ap.add_argument("--count", action="store_true", help="print the number of expressions and stop")
    args = ap.parse_args()
    exprs = expressions()
    if args.count:
        print(f"{len(exprs)} expressions: " + ", ".join(f"{sum(1 for t, _ in exprs if t == k)} {TYPES[k]}" for k in TYPES))
        return 0
    for p in (args.use_home, args.plugin_jar, args.tlc_jar):
        if not os.path.exists(p):
            print(f"missing input: {p}")
            return 2
    plan = chunks(exprs, args.only)
    work = os.path.abspath(args.keep) if args.keep else tempfile.mkdtemp(prefix="expr-")
    os.makedirs(work, exist_ok=True)
    home = scratch_home(os.path.abspath(args.use_home), os.path.abspath(args.plugin_jar), work, "main")
    tlc = os.path.abspath(args.tlc_jar)
    try:
        findings, compared = [], 0
        with ThreadPoolExecutor(max_workers=args.jobs) as pool:
            jobs = [pool.submit(run_chunk, home, tlc, os.path.join(work, f"m{idx}"), kind, idx, ex) for kind, idx, ex in plan]
            for (kind, idx, ex), job in zip(plan, jobs):
                f, c = job.result()
                findings += f
                compared += c
                print(f"Expr{idx}: {len(ex)} {TYPES[kind]} expressions, {c} values compared, {len(f)} differences")
        total = sum(len(ex) for _, _, ex in plan)
        if findings:
            print("\n".join(findings[:40]))
            print(f"FAIL {len(findings)} findings in {total} expressions")
            return 1
        print(f"PASS {total} expressions in {len(STATES)} states, {compared} values equal")
        return 0
    finally:
        shutil.rmtree(home, ignore_errors=True)
        if not args.keep:
            shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
