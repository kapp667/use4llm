#!/usr/bin/env python3
"""Checks that the value TLC computes for an expression of the generated TLA+ is the value USE computes.

Usage: python3 -I expr_check.py <USE home> <plugin jar> <tla2tools.jar> [--jobs N] [--keep DIR] [--only TYPE] [--count]

The check generates every expression of the grammar below (depth 2 or less) and puts each one in a query
operation of a small model: one object whose Integer attribute `n` runs from -3 to 3 through `inc`, and a Boolean
attribute `p` that `inc` sets. Per model (a chunk of at most CHUNK queries), one USE run prints the value of every
query in each of the seven states, and one TLC run prints the value of the generated operator of every query in the
same states. The check passes when both runs print the same value for every query in every state. Invariants over a
class with two objects are judged the same way, by USE's `check` against the generated invariant operators. SKILL.md
has the grammar and the scope.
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
TYPES = {"I": "Integer", "B": "Boolean", "S": "String", "Z": "Set(Integer)", "Q": "Sequence(Integer)",
         "G": "Bag(Integer)", "M": "Map(Integer, Integer)"}
# Operand kinds that no query returns: an index, and a tuple with the fields `first` and `second`.
OPERANDS = ["K", "T"]

# Operands with no operation of the grammar in them: constants in -3..3, the two attributes, literals and ranges.
LEAVES = {
    "I": ["self.n", "(-3)", "2"],
    "B": ["true", "self.p"],
    "S": ["''", "'a'", "'ab'"],
    "Z": ["Set{1, 2}", "Set{-1, self.n}", "Set{self.n..2}"],
    "Q": ["Sequence{1, 2, 3}", "Sequence{self.n, -1}", "Sequence{3, 1, 2}", "Sequence{self.n..2}"],
    "G": ["Bag{1, 1, 2}", "Bag{self.n, 2, 2}", "Bag{1..3, self.n}"],
    "M": ["Map{1 |-> 2, 2 |-> self.n}", "Map{1 |-> 1, 1 |-> 2}", "Map{self.n |-> 1}"],
    "K": ["1", "2", "self.n"],
    "T": ["Tuple{first=1, second=2}", "Tuple{first=self.n, second=2}", "Tuple{first=2, second=self.n}"],
    # A collection that is undefined in every state: the attribute `u` is never set. Only the quantifiers read it (#252).
    "U": ["self.u"],
}
# The bodies of the iterators. A body is part of its operation, so an iterator over a leaf has depth 1.
PREDICATES = ["x > 0", "x <= self.n", "x.mod(2) = 0", "x * x > 2"]
MAPPERS = ["x + 1", "x * x", "-x", "x div 2"]


# The limits of `powerset()` (16 elements) and `functions()` (65,536 maps). Each runs at the empty input, at the limit and
# at the limit plus one. The first six have a value in USE and in TLC. The last three stop in both, with USE's message.
LIMIT_VALUES = [
    "Set{3..2}->powerset()->size()",
    "Set{1..16}->powerset()->size()",
    "Set{3..2}->functions(Set{1, 2})->size()",
    "Set{1, 2}->functions(Set{3..2})->size()",
    "Set{1..16}->functions(Set{1, 2})->size()",
    "Set{1}->functions(Set{1..65536})->size()",
]
LIMIT_OVER = [
    "Set{1..17}->powerset()->size()",
    "Set{1..17}->functions(Set{1, 2})->size()",
    "Set{1}->functions(Set{1..65537})->size()",
]


# Operands that are undefined in every state (an attribute that is never set, a division by 0) and one defined control.
DEEP_LEAVES = ["self.z", "(self.n div 0)", "2"]
# One operation per level, so that the operand sits at each depth from 1 to 6 under a different guard.
DEEP_INT = ["(2 + {0})", "({0} * self.n)", "(-({0}))", "(7 - {0})", "(({0}).mod(5))", "({0} div 2)"]
DEEP_BOOL = ["(true and {0})", "(false or {0})", "(not {0})", "({0} xor false)", "(true implies {0})", "({0} or true)"]


def nested(first, ops, leaves):
    """Each leaf under 1 to len(ops) operations."""
    out = []
    for leaf in leaves:
        text = first.format(leaf)
        for op in ops:
            text = op.format(text)
            out.append(text)
    return out


DEEP = {"I": nested("{0}", DEEP_INT, DEEP_LEAVES), "B": nested("({0} > 0)", DEEP_BOOL, DEEP_LEAVES)}

# Invariants over a class with two objects, as (context variables, name, body). A name that starts with H holds in every
# reachable state, and one that starts with V is violated in at least one.
INVARIANTS = [
    ("", "H0", "self.n <= 3"), ("", "V0", "self.n < 2"),
    ("a : ", "H1", "a.n <= 3"), ("a : ", "V1", "a.n < 2"),
    ("a, b : ", "H2", "a.n + b.n <= 6"), ("a, b : ", "V2", "a.n + b.n < 4"),
    ("a, b, d : ", "H3", "a.n + b.n + d.n <= 9"), ("a, b, d : ", "V3", "a.n + b.n + d.n < 7"),
    ("a, b : ", "HSame", "a = b or a <> b"), ("a, b : ", "VSame", "a <> b"),
    ("self : ", "HSelf", "self.n <= 3"), ("self : ", "VSelf", "self.n < 2"),
    ("a : ", "HBare", "n <= 3"), ("a : ", "VBare", "n < 2"),
    ("n : ", "HAttr", "n.n <= 3"), ("n : ", "VAttr", "n.n < 2"),
    ("a, b : ", "HQuery", "a.over(b)"), ("a, b : ", "VQuery", "a.under(b)"),
    ("a : ", "HIter", "Set{1, 2}->forAll(a | a > 0) and a.n <= 3"), ("a : ", "VIter", "Set{1, 2}->forAll(a | a > 0) and a.n < 2"),
    ("a, b : ", "HLong", "a.n + b.n + a.n + b.n + a.n + b.n >= 0"), ("a, b : ", "VLong", "a.n + b.n + a.n + b.n + a.n + b.n < 12"),
    ("a, b : ", "HUndef", "(a.z + b.n + a.n + 1).isUndefined()"), ("a, b : ", "VUndef", "a.n + b.n + a.z + 1 > 0"),
]
COUNTERS = range(4)  # the values of `n` of each object in the invariant model


def invariant_model():
    lines = "\n".join(f"context {v}C inv {name}: {body}" for v, name, body in INVARIANTS)
    return f"""@tla(invariants="every-state")
model InvN

@tla(objects="2", step="new")
class C
attributes
  n : Integer init: 0
  z : Integer
operations
  over(a : C) : Boolean = a.n <= self.n + 3
  under(a : C) : Boolean = a.n < self.n + 2
  @tla(step="call")
  inc()
  begin
    self.n := self.n + 1
  end
  pre below: self.n < {COUNTERS[-1]}
end

constraints
{lines}
"""


def run_invariants(home, tlc_jar, folder):
    """USE's `check` and the generated invariant operators, in the states with no object, one object and two objects."""
    os.makedirs(folder, exist_ok=True)
    model = os.path.join(folder, "InvN.use")
    with open(model, "w", encoding="utf-8") as fh:
        fh.write(invariant_model())
    # A state is (n of the first object, n of the second), with -1 for an object that does not exist.
    cmds, states = ["check", "!create c1 : C"], [(-1, -1)]
    for a in COUNTERS:
        cmds += [f"!c1.n := {a}", "check"]
        states.append((a, -1))
    cmds.append("!create c2 : C")
    for a in COUNTERS:
        for b in COUNTERS:
            cmds += [f"!c1.n := {a}", f"!c2.n := {b}", "check"]
            states.append((a, b))
    for name, text in (("use.cmd", "\n".join(cmds) + "\n"), ("gen.cmd", "tla out\n")):
        with open(os.path.join(folder, name), "w", encoding="utf-8") as fh:
            fh.write(text)
    gen = run_use(home, model, os.path.join(folder, "gen.cmd"), folder)
    spec = os.path.join(folder, "out", "InvN.tla")
    if not os.path.exists(spec):
        refusals = [ln for ln in gen.splitlines() if "Error" in ln]
        return [f"InvN: the plugin wrote no spec: {' | '.join(refusals[:3]) or gen[-300:]}"], 0
    names = [name for _, name, _ in INVARIANTS]
    verdicts = re.findall(r"^checking invariant \(\d+\) `C::(\w+)': (\w+)", run_use(home, model, os.path.join(folder, "use.cmd"), folder), re.M)
    if len(verdicts) != len(names) * len(states):
        return [f"InvN: USE printed {len(verdicts)} verdicts for {len(names) * len(states)} checks"], 0
    use = {(states[i // len(names)], name): word == "OK" for i, (name, word) in enumerate(verdicts)}
    findings = []
    for name in names:
        holds = all(use[s, name] for s in states)
        if holds != name.startswith("H"):
            findings.append(f"InvN {name}: USE says it {'holds' if holds else 'is violated'}, against the name of this check")
    cfg = open(os.path.join(folder, "out", "InvN.cfg"), encoding="utf-8").read()
    findings += [f"InvN {name}: the configuration does not check it" for name in names if f"INVARIANT {name}\n" not in cfg]
    alive = " , ".join(f"IF Object_C_{k} \\in C THEN C_n[Object_C_{k}] ELSE -1" for k in (1, 2))
    row = f'Row == PrintT(<<"row", {alive}, <<{", ".join(names)}>>>>)\n'
    tla = open(spec, encoding="utf-8").read().replace("\n====", "\n" + row + "====")
    os.makedirs(os.path.join(folder, "tlc"), exist_ok=True)
    for name, text in (("InvN.tla", tla), ("InvN.cfg", re.sub(r"^INVARIANT .*\n", "", cfg, flags=re.M) + "INVARIANT Row\n")):
        with open(os.path.join(folder, "tlc", name), "w", encoding="utf-8") as fh:
            fh.write(text)
    run = subprocess.run(["java", "-XX:+UseParallelGC", f"-Djava.io.tmpdir={folder}", "-cp", tlc_jar, "tlc2.TLC", "-workers", "1",
                          "-metadir", os.path.join(folder, "tlc", "meta"), "-config", "InvN.cfg", "InvN.tla"],
                         cwd=os.path.join(folder, "tlc"), stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                         stderr=subprocess.STDOUT, text=True, timeout=900)
    if "No error has been found" not in run.stdout:
        return findings + [f"InvN: TLC did not finish clean: {run.stdout[-400:]!r}"], 0
    seen = {}
    for m in re.finditer(r'^<<\s*"row",\s*(-?\d+),\s*(-?\d+),\s*<<(.*?)>>\s*>>$', re.sub(r"\n[ \t]+", " ", run.stdout), re.M):
        seen[int(m.group(1)), int(m.group(2))] = [v.strip() == "TRUE" for v in m.group(3).split(",")]
    count = 0
    for s in states:
        if s not in seen:
            findings.append(f"InvN n={s}: TLC did not reach this state")
            continue
        for name, got in zip(names, seen[s]):
            count += 1
            if got != use[s, name]:
                findings.append(f"InvN {name} n={s}: USE {'OK' if use[s, name] else 'FAILED'}, TLC {got}")
    return findings, count


class Template(NamedTuple):
    result: str
    args: tuple
    fmt: str
    nests: bool  # whether an expression of this template may be an operand of another operation
    deep: bool = True  # whether an operand of this template may be replaced by a depth-1 expression


def templates():
    t = []

    def add(result, args, fmt, nests, deep=True):
        t.append(Template(result, tuple(args), fmt, nests, deep))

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
        add("B", "U", "({0}->exists(x | " + p + "))", False, False)
        add("B", "U", "({0}->forAll(x | " + p + "))", False, False)
        add("Z", "Z", "({0}->select(x | " + p + "))", True)
        add("Z", "Z", "({0}->reject(x | " + p + "))", True)
    for m in MAPPERS:
        add("Z", "Z", "({0}->collect(x | " + m + ")->asSet())", True)
    for op in ["union", "intersection"]:
        add("Z", "ZZ", "({0}->" + op + "({1}))", True)
    add("Z", "ZZ", "({0} - {1})", True)
    add("S", "SS", "(({0}).concat({1}))", True)
    # Sequences.
    add("Q", "QKK", "({0}->subSequence({1}, {2}))", True)
    add("Q", "QQ", "({0}->union({1}))", True)
    for k in ["x", "-x", "x.mod(2)", "x * x"]:
        add("Q", "Q", "({0}->sortedBy(x | " + k + "))", False)
    add("I", "Q", "({0}->size())", False)
    add("B", "QQ", "({0} = {1})", False, False)
    # Tuples.
    add("I", "T", "({0}.first)", False)
    add("I", "T", "({0}.second)", False)
    add("B", "TT", "({0} = {1})", False)
    add("B", "TT", "({0} <> {1})", False)
    add("I", "ZZ", "({0}->product({1})->size())", False, False)
    add("B", "ZZT", "({0}->product({1})->includes({2}))", False, False)
    # Bags.
    add("G", "GG", "({0}->union({1}))", True)
    add("G", "GZ", "({0}->union({1}))", True)
    add("I", "GI", "({0}->count({1}))", False, False)
    add("I", "G", "({0}->size())", False)
    add("B", "GG", "({0} = {1})", False)
    add("Z", "GG", "(Set{{{0}, {1}}}->flatten())", False, False)
    # Maps.
    add("M", "MII", "({0}->put({1}, {2}))", True, False)
    add("I", "MI", "({0}->get({1}))", False)
    add("Z", "M", "({0}->keys())", True)
    add("B", "MM", "({0} = {1})", False)
    # Sets of collections.
    add("Z", "ZZ", "(Set{{{0}, {1}}}->flatten())", False, False)
    add("Z", "QQ", "(Set{{{0}, {1}}}->flatten())", False, False)
    add("I", "Z", "({0}->powerset()->size())", False)
    add("B", "ZZ", "({0}->powerset()->includes({1}))", False, False)
    add("I", "ZZ", "({0}->functions({1})->size())", False, False)
    return t


def expressions():
    """Every expression of depth 2 or less, as (type, text) with no repeat, in a fixed order."""
    tpl = templates()
    leaves = {k: list(v) for k, v in LEAVES.items()}
    depth1 = {k: [] for k in TYPES}
    for t in tpl:
        for args in _product([leaves[a] for a in t.args]):
            depth1[t.result].append(t.fmt.format(*args))
    nestable = {k: [] for k in list(TYPES) + OPERANDS}
    for t in tpl:
        if t.nests:
            for args in _product([leaves[a] for a in t.args]):
                nestable[t.result].append(t.fmt.format(*args))
    depth2 = {k: [] for k in TYPES}
    for t in tpl:
        for slot in range(len(t.args) if t.deep else 0):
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


def model_text(name, kind, exprs, top=3):
    ops = "\n".join(f"  q{i}() : {TYPES[kind]} = {e}" for i, e in enumerate(exprs))
    calls = "\n".join(f"  inv c{i}: self.q{i}() = self.q{i}() or true" for i in range(len(exprs)))
    return f"""@tla(invariants="every-state")
model {name}

@tla(objects="1", step="new")
class C
attributes
  n : Integer init: -3
  p : Boolean init: false
  u : Set(Integer)
  z : Integer
operations
{ops}
  @tla(step="call")
  inc()
  begin
    self.n := self.n + 1;
    self.p := self.n >= 0
  end
  pre below: self.n < {top}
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


def pairs(body):
    """The (key, value) pairs of a USE map body `1->2,3->4` or of a TLC function `1 :> 2 @@ 3 :> 4`."""
    body = body.strip()
    if not body:
        return []
    if "|->" in body:
        return [tuple(element(x) for x in kv.split("|->")) for kv in body.split(",")]
    if ":>" in body:
        return [tuple(element(x) for x in kv.split(":>")) for kv in body.split("@@")]
    # TLC prints a function on 1..n as a tuple
    return [(str(i + 1), element(x)) for i, x in enumerate(body.split(","))]


def canonical(text, kind=None):
    """One spelling for a value of USE or of TLC: a set is its sorted elements, a sequence is its elements in order,
    a bag is its counts by element and a map is its values by key."""
    text = text.strip()
    if text in ("null", "Undef"):
        return "U"
    if kind == "Q":
        m = re.fullmatch(r"(?:Sequence\{(.*)\}|<<(.*)>>)", text)
        body = (m.group(1) if m.group(1) is not None else m.group(2)).strip()
        return "[" + ",".join(element(x) for x in body.split(",")) + "]" if body else "[]"
    if kind == "G":
        m = re.fullmatch(r"(?:Bag\{(.*)\}|\((.*)\)|<<(.*)>>)", text)
        body = next(g for g in m.groups() if g is not None).strip()
        if text.startswith("Bag"):
            counts = {}
            for x in (element(x) for x in body.split(",")) if body else []:
                counts[x] = counts.get(x, 0) + 1
        else:
            counts = dict(pairs(body))
        return "bag{" + ",".join(f"{k}:{counts[k]}" for k in sorted(counts)) + "}"
    if kind == "M":
        m = re.fullmatch(r"(?:Map\{(.*)\}|\((.*)\)|<<(.*)>>)", text)
        body = next(g for g in m.groups() if g is not None).strip()
        return "map{" + ",".join(f"{k}:{v}" for k, v in sorted(pairs(body))) + "}"
    m = re.fullmatch(r"(-?\d+)\.\.(-?\d+)", text)
    if m:  # TLC prints a set of consecutive integers as an interval
        return canonical("{" + ",".join(str(i) for i in range(int(m.group(1)), int(m.group(2)) + 1)) + "}")
    m = re.fullmatch(r"(?:Set|Bag)?\{(.*)\}", text)
    if m:
        body = m.group(1).strip()
        elems = [element(x) for x in body.split(",")] if body else []
        return "{" + ",".join(sorted(set(elems), key=lambda s: (s == "U", len(s), s))) + "}"
    return element(text)


def use_values(output, kind):
    """The values of the queries by (state index, query index), and the lines that are not a value."""
    values = [canonical(m.group(1), kind) for m in re.finditer(r"^-> (.*) : [A-Za-z]+(?:\(.*\))?$", output, re.M)]
    problems = [ln for ln in output.splitlines() if ln.startswith("Error") or "rror:" in ln]
    return values, problems


def run_chunk(home, tlc_jar, folder, kind, idx, exprs, states=STATES):
    name = f"Expr{idx}"
    os.makedirs(folder, exist_ok=True)
    model = os.path.join(folder, name + ".use")
    with open(model, "w", encoding="utf-8") as fh:
        fh.write(model_text(name, kind, exprs, states[-1]))
    n = len(exprs)
    cmds = ["!create c : C"]
    for s in states:
        cmds += [f"? c.q{i}()" for i in range(n)]
        if s != states[-1]:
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
    got, problems = use_values(use_out, kind)
    if problems or len(got) != n * len(states):
        findings.append(f"{name}: USE printed {len(got)} values for {n * len(states)} queries: {' | '.join(problems[:3])}")
        return findings, 0
    tla = open(os.path.join(folder, "out", name + ".tla"), encoding="utf-8").read()
    rows = []
    for i in range(n):
        m = re.search(rf"^C_q{i}\(self((?:, v__\w+)*)\) ==", tla, re.M)
        if not m:
            findings.append(f"{name}: no operator C_q{i} in the generated spec")
            return findings, 0
        args = "".join(", " + a.strip()[3:] for a in m.group(1).split(",")[1:])
        rows.append(f'PrintT(<<C_n[Object_C_1], "q{i}", C_q{i}(Object_C_1{args})>>)')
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
    # TLC wraps a long value over indented lines: join them first.
    joined = re.sub(r"\n[ \t]+", " ", run.stdout)
    for m in re.finditer(r'^<<\s*(-?\d+),\s*"q(\d+)",\s*(.*?)\s*>>$', joined, re.M):
        seen[(int(m.group(1)), int(m.group(2)))] = canonical(m.group(3), kind)
    count = 0
    for si, s in enumerate(states):
        for i in range(n):
            u, t = got[si * n + i], seen.get((s, i))
            count += 1
            if t is None:
                findings.append(f"{name} q{i} n={s}: TLC printed no value, USE gives {u}  [{exprs[i]}]")
            elif u != t:
                findings.append(f"{name} q{i} n={s}: USE {u}, TLC {t}  [{exprs[i]}]")
    return findings, count


def run_over(home, tlc_jar, folder, expr):
    """The limit plus one: USE refuses the query with a limit message, and `tla -check` reports the same message."""
    name = "Over"
    os.makedirs(folder, exist_ok=True)
    model = os.path.join(folder, name + ".use")
    with open(model, "w", encoding="utf-8") as fh:
        fh.write(model_text(name, "I", [expr], -3))
    with open(os.path.join(folder, "use.cmd"), "w", encoding="utf-8") as fh:
        fh.write("!create c : C\n? c.q0()\n")
    with open(os.path.join(folder, "check.cmd"), "w", encoding="utf-8") as fh:
        fh.write(f"tla -check -tlc {tlc_jar} out\n")
    use_out = run_use(home, model, os.path.join(folder, "use.cmd"), folder)
    m = re.search(r"^-> Could not evaluate\. (.*)$", use_out, re.M)
    if not m:
        return [f"{name}: USE gave no limit message for [{expr}]: {use_out[-200:]!r}"]
    tla_out = run_use(home, model, os.path.join(folder, "check.cmd"), folder)
    want = "Error: tla: EVALUATION_ERROR " + m.group(1)
    if want not in tla_out.splitlines():
        return [f"{name}: USE says {m.group(1)!r}, the plugin says {tla_out[-300:]!r}  [{expr}]"]
    return []


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("use_home")
    ap.add_argument("plugin_jar")
    ap.add_argument("tlc_jar")
    ap.add_argument("--jobs", type=int, default=2)
    ap.add_argument("--keep")
    ap.add_argument("--only", choices=sorted(TYPES) + ["L", "N"], help="one type, L for the limits, or N for the invariants and the deep nests")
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
    if args.only in (None, "L"):
        plan.append(("I", len(plan), LIMIT_VALUES))  # one state: each query is a constant
    inv = args.only in (None, "N")
    if inv:
        for kind, deep in DEEP.items():
            plan.append((kind, len(plan), deep))
    work = os.path.abspath(args.keep) if args.keep else tempfile.mkdtemp(prefix="expr-")
    os.makedirs(work, exist_ok=True)
    home = scratch_home(os.path.abspath(args.use_home), os.path.abspath(args.plugin_jar), work, "main")
    tlc = os.path.abspath(args.tlc_jar)
    try:
        findings, compared = [], 0
        with ThreadPoolExecutor(max_workers=args.jobs) as pool:
            over = LIMIT_OVER if args.only in (None, "L") else []
            jobs_over = [pool.submit(run_over, home, tlc, os.path.join(work, f"over{j}"), e) for j, e in enumerate(over)]
            jobs = [pool.submit(run_chunk, home, tlc, os.path.join(work, f"m{idx}"), kind, idx, ex,
                                STATES if kind != "I" or ex is not LIMIT_VALUES else STATES[:1]) for kind, idx, ex in plan]
            job_inv = pool.submit(run_invariants, home, tlc, os.path.join(work, "inv")) if inv else None
            for (kind, idx, ex), job in zip(plan, jobs):
                f, c = job.result()
                findings += f
                compared += c
                print(f"Expr{idx}: {len(ex)} {TYPES[kind]} expressions, {c} values compared, {len(f)} differences")
            for j, expr in enumerate(over):
                f = jobs_over[j].result()
                findings += f
                print(f"Over{j}: limit plus one, {len(f)} differences  [{expr}]")
            if job_inv:
                f, c = job_inv.result()
                findings += f
                compared += c
                print(f"InvN: {len(INVARIANTS)} invariants, {c} values compared, {len(f)} differences")
        total = sum(len(ex) for _, _, ex in plan) + len(over) + (len(INVARIANTS) if inv else 0)
        if findings:
            print("\n".join(findings[:40]))
            print(f"FAIL {len(findings)} findings in {total} expressions")
            return 1
        print(f"PASS {total} expressions, {compared} values equal")
        return 0
    finally:
        shutil.rmtree(home, ignore_errors=True)
        if not args.keep:
            shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
