#!/usr/bin/env python3
"""Checks that the TLA+ the plugin generates for two `process` operations has the states USE's `step p` reaches.

Usage: python3 -I process_check.py <USE home> <plugin jar> <tla2tools.jar> [--jobs N] [--keep DIR] [--only NAME]

For every pair of bodies and start value of the scope, a breadth-first search through the real USE shell over
`step p1` and `step p2` is compared with the graph that TLC explores on the generated spec: the states, the
transitions, and the states where no process can step. See SKILL.md for the scope, the projection and the verdicts.
"""
import argparse
import itertools
import os
import re
import shutil
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor
from typing import NamedTuple, Optional


class Step(NamedTuple):
    """One labelled step of a process body: `label L: [await G;] stmts`."""
    label: str
    guard: Optional[str]
    stmts: str


class Proc(NamedTuple):
    """A procedure: a labelled operation of Counter that a process step calls. `@name` in a statement is the
    operation's name for the case, and `local` is the text of its `declare`, if any."""
    name: str
    params: str
    local: str
    steps: tuple


class Case(NamedTuple):
    """Process p1 of class A runs `body_a`, process p2 of class B runs `body_b`, over one Counter c.
    `procs` are the procedures that the bodies call."""
    name: str
    body_a: tuple
    body_b: tuple
    n0: int
    free0: bool
    procs: tuple = ()
    raw: Optional[int] = None  # the number of distinct states that TLC must report, when the case states it


CALL_REFUSED = "which no label, goto or end of a loop turn or body follows"  # USE's refusal of a call inside a choice
N, T, FREE = "self.c.n", "self.t", "self.c.free"
RACE = (Step("Read", None, f"{T} := {N}"), Step("Write", None, f"{N} := {T} + 1"))
LOCKED = (Step("Acq", FREE, f"{FREE} := false"), Step("Read", None, f"{T} := {N}"),
          Step("Write", None, f"{N} := {T} + 1"), Step("Rel", None, f"{FREE} := true"))
WAIT = (Step("V", None, f"{N} := {N} + 1"), Step("W", FREE, f"{N} := {N} + 10"))
OPEN = (Step("R", None, f"{T} := {N}"), Step("S", None, f"{FREE} := true"))
LOOP = (Step("S", None, f"{N} := {N} + 1"), Step("F", None, f"if {N} < 3 then goto S end"), Step("E", None, f"{T} := {N}"))
AWLOOP = (Step("S", f"{N} < 2", f"{N} := {N} + 1"), Step("F", None, f"if {N} < 2 then goto S end"))
TWOAW = (Step("A", FREE, f"{FREE} := false"), Step("B", f"{N} > 0", f"{N} := {N} - 1; {FREE} := true"))
ATOMIC = (Step("A", None, f"{N} := {N} + 1; {T} := {N}"),)
# Choices. A step with `either` or `with` is run by `step p c1 c2 ...`: the numbers pick a branch (from 1) and an
# element of a range in USE's order (from 1). A branch or a body that opens with an await is disabled when it is false.
EITHER = (Step("E", None, f"either await {FREE}; {FREE} := false | {N} := {N} + 1 end"), Step("R", None, f"{T} := {N}"))
WITH = (Step("W", None, f"with v in Set{{1, 2}} - Set{{{N}, {N} + 1}} do await v > {N}; {T} := v; {N} := v end"),
        Step("X", None, f"{T} := {T} + 1"))
WIDE = (Step("W", None, f"with v in Set{{1, 2, 3}} - Set{{{N}}} do {T} := v; {N} := {N} + v end"),)
NESTED = (Step("P", None, f"either await {FREE}; with v in Set{{1, 2}} - Set{{{T}}} do {T} := v; {N} := {N} + v end"
                          f" | await {N} < 2; {N} := {N} + 1 end"), Step("Q", None, f"{FREE} := true"))
# Procedures: labelled operations of Counter, called from a process step as `self.c.@name(args)`. The call ends the
# step and the callee's first label is the next position; the return runs on to the label after the call. A label
# is unique in a case, in the processes and the procedures, because the spec names an action after its label.
ADD = Proc("add", "k : Integer", "declare l : Integer;",
           (Step("Rd", None, "l := self.n"), Step("Wr", None, "self.n := l + k")))
BUMP = Proc("bump", "k : Integer", "", (Step("Bp", None, "self.n := self.n + k"),))
ACQ = Proc("acquire", "", "", (Step("Acq", "self.free", "self.free := false"),))
REL = Proc("release", "", "", (Step("Rel", None, "self.free := true"),))
INNER = Proc("inner", "k : Integer", "", (Step("I1", None, "self.n := self.n + k"),))
OUTER = Proc("outer", "k : Integer", "", (Step("O1", None, "self.@inner(k)"), Step("O2", None, "self.n := self.n + 10")))
PCALL = (Step("Start", None, "self.c.@add(1)"),)
PCALL_END = (Step("Start", None, "self.c.@add(1)"), Step("End", None, f"{T} := {N}"))
PLOCK = (Step("Start", None, "self.c.@acquire()"), Step("Crit", None, "self.c.@add(1)"),
         Step("Leave", None, "self.c.@release()"))
PNEST = (Step("Start", None, "self.c.@outer(1)"), Step("End", None, f"{T} := {N}"))
PLOOP = (Step("Call", None, "self.c.@bump(1)"), Step("Next", None, f"{T} := {T} + 1; if {T} < 2 then goto Call end"),
         Step("Fin", None, f"{FREE} := true"))
PBRANCH = (Step("Pick", None, f"if {N} < 1 then self.c.@bump(1) end"), Step("End", None, f"{T} := {N}"))
# A call inside a choice: USE fails it when the step runs (no label, goto or end of a loop turn or body follows it
# inside an either branch or a with body), so the plugin must refuse with the message and USE must make no move.
PEITHER = (Step("Alt", None, "either self.c.@bump(1) | self.c.@bump(2) end"), Step("End", None, f"{T} := {N}"))
PWITH = (Step("Alt", None, "with v in Set{1, 2} do self.c.@bump(v) end"), Step("End", None, f"{T} := {N}"))
PAIRS = [("race", RACE, RACE), ("locked", LOCKED, LOCKED), ("locked-race", LOCKED, RACE), ("wait", WAIT, WAIT),
         ("wait-open", WAIT, OPEN), ("goto-loop", LOOP, LOOP), ("await-loop", AWLOOP, AWLOOP),
         ("await-loop-goto", AWLOOP, LOOP), ("two-awaits", TWOAW, TWOAW), ("atomic-race", ATOMIC, RACE),
         ("either", EITHER, EITHER), ("either-race", EITHER, RACE), ("with", WITH, WITH), ("with-either", WITH, EITHER),
         ("with-wide-race", WIDE, RACE), ("nested", NESTED, NESTED), ("nested-open", NESTED, OPEN)]
# Procedure pairs: (name, body of p1, body of p2, procedures, TLC's distinct states at (0, true) when stated).
# `proc-race` and `proc` are the models of the PlusCal probes ProcRace.tla (19 states) and Proc.tla (39 states).
PROC_PAIRS = [("proc-race", PCALL, PCALL, (ADD,), 19), ("proc-call", PCALL_END, PCALL_END, (ADD,), None),
              ("proc", PLOCK, PLOCK, (ACQ, ADD, REL), 39), ("proc-nested", PNEST, PNEST, (OUTER, INNER), None),
              ("proc-nested-race", PNEST, RACE, (OUTER, INNER), None), ("proc-loop", PLOOP, PLOOP, (BUMP,), None),
              ("proc-branch", PBRANCH, PBRANCH, (BUMP,), None),
              ("proc-either", PEITHER, PEITHER, (BUMP,), None), ("proc-with", PWITH, PWITH, (BUMP,), None)]
# The pairs where agreement is a cut: the code and the removed operations that the slice line of the plugin must name.
# USE fails the call of a procedure inside an either branch or a with body, so the plugin removes each process
# operation that holds one, and no step of that operation is left in the spec.
REMOVED_RUNS = "A0::run(UNKNOWN_STATEMENT),B0::run(UNKNOWN_STATEMENT)"
REFUSED = {"proc-either": ("UNKNOWN_STATEMENT", REMOVED_RUNS),
           "proc-with": ("UNKNOWN_STATEMENT", REMOVED_RUNS)}
STARTS = ((0, False), (0, True), (1, True))  # (n, free) at the start


def case_list(only=None):
    plain = [Case(f"{name}/n={n0}/free={str(f0).lower()}", a, b, n0, f0) for name, a, b in PAIRS
             if only in (None, name) for n0, f0 in STARTS]
    procs = [Case(f"{name}/n={n0}/free={str(f0).lower()}", a, b, n0, f0, ps, raw if (n0, f0) == (0, True) else None)
             for name, a, b, ps, raw in PROC_PAIRS if only in (None, name) for n0, f0 in STARTS]
    return plain + procs


def steps_of(body, case):
    """The steps a process can be at: its body and the steps of every procedure."""
    return tuple(body) + tuple(s for p in case.procs for s in p.steps)


# ---------------------------------------------------------------- the model text
def body_text(body, i):
    text = ";\n    ".join(f"label {s.label}: " + (f"await {s.guard}; " if s.guard else "") + s.stmts for s in body)
    return re.sub(r"@(\w+)", lambda m: f"{m.group(1)}{i}", text)


def process_class(name, body, i):
    return (f"@tla(objects=\"1\")\nclass {name}\nattributes\n  c : Counter\n  t : Integer\noperations\n"
            f"  process run()\n  begin\n    {body_text(body, i)}\n  end\nend\n\n")


def proc_text(p, i):
    return (f"  {p.name}{i}({p.params})\n  begin\n" + (f"    {p.local}\n" if p.local else "")
            + f"    {body_text(p.steps, i)}\n  end\n")


def counter_class(cases):
    text = "@tla(objects=\"1\")\nclass Counter\nattributes\n  n : Integer\n  free : Boolean\n"
    ops = "".join(proc_text(p, i) for i, c in enumerate(cases) for p in c.procs)
    return text + (f"operations\n{ops}" if ops else "") + "end\n\n"


def model_text(cases, with_world):
    """One model for every case: classes A<i> and B<i> for case i, and one Counter. The plugin reads each case
    alone (with a World::setup that builds the objects), the shell reads all of them and builds objects by commands."""
    text = "@tla(init=\"World::setup\")\nmodel M\n\n" if with_world else "model M\n\n"
    if with_world:
        c = cases[0]
        text += ("@tla(objects=\"1\")\nclass World\noperations\n  setup()\n  begin\n    declare c : Counter, p : A0, q : B0;\n"
                 f"    c := new Counter;\n    c.n := {c.n0};\n    c.free := {str(c.free0).lower()};\n    p := new A0;\n"
                 "    p.c := c;\n    p.t := 0;\n    q := new B0;\n    q.c := c;\n    q.t := 0\n  end\nend\n\n")
    text += counter_class(cases)
    for i, c in enumerate(cases):
        text += process_class(f"A{i}", c.body_a, i) + process_class(f"B{i}", c.body_b, i)
    return text


# ---------------------------------------------------------------- the shell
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


def run_use(home, model, cmds, work, tag):
    mpath, cpath = os.path.join(work, f"{tag}.use"), os.path.join(work, f"{tag}.cmd")
    with open(mpath, "w", encoding="utf-8") as fh:
        fh.write(model)
    with open(cpath, "w", encoding="utf-8") as fh:
        fh.write(cmds)
    r = subprocess.run(["java", "-jar", os.path.join(home, "lib", "use-gui.jar"), f"-H={home}", "-nogui", "-nr",
                        mpath, cpath], stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, timeout=900)
    return r.stdout


# ---------------------------------------------------------------- the projection
# A state is (n, free, t1, t2, pc1, pc2): the attributes of c, the attribute t of each process, and the position of
# each process. USE says a position as `at label L`, `blocked at await G` or `is done`. The position of a blocked
# process is the label of the step that opens with the await G: the step is not run, so USE and the spec stay at its
# label. The projection reads G from the body of the case, which the model text came from, not from the plugin.
# TLC's position is the value of the pc variable of the process: a label, or "Done".

def label_of(steps, listing_position):
    kind, text = listing_position
    if kind == "done":
        return "Done"
    if kind == "at":
        return text
    found = [s.label for s in steps if s.guard == text]
    return found[0] if found else f"?await {text}"


def parse_listing(lines, case):
    """The positions of p1 and p2 from the lines of a bare `step`, or a string saying why not."""
    pos = {}
    for line in lines:
        m = re.fullmatch(r"Process (p[12]) (?:at label (\w+)(?: in \w+::\w+)*|blocked at await (.+?)(?: in \w+::\w+)*|is (done))\.", line)
        if not m:
            return f"unexpected listing line {line!r}"
        pid, label, guard, done = m.groups()
        body = steps_of(case.body_a if pid == "p1" else case.body_b, case)
        pos[pid] = label_of(body, ("done", None) if done else ("at", label) if label else ("blocked", guard)), bool(guard)
    if sorted(pos) != ["p1", "p2"]:
        return f"unexpected listing {lines!r}"
    return pos


def parse_tuple(lines):
    for line in lines:
        m = re.match(r"-> Tuple\{n=(-?\d+|null),free=(\w+),t1=(-?\d+|null),t2=(-?\d+|null)\}", line)
        if m:
            n, f, t1, t2 = m.groups()
            return (None if n == "null" else int(n), f == "true" if f != "null" else None,
                    None if t1 == "null" else int(t1), None if t2 == "null" else int(t2))
    return f"no tuple in {lines!r}"


# ---------------------------------------------------------------- TLC's graph
def tla_graph(shell_home, tlc_jar, work, case, tag):
    """(states, edges, sinks, (error, raw)) of TLC's graph of the spec that the plugin generates for the case. `raw` is
    the number of distinct states of TLC, which the projection merges when they differ only in a frame variable."""
    folder = os.path.join(work, tag)
    os.makedirs(folder)
    out = os.path.join(folder, "out")
    transcript = run_use(shell_home, model_text([case], True), f"tla {out}\n", folder, "gen")
    if case.name.split("/")[0] in REFUSED:
        line = next((x for x in transcript.splitlines() if x.startswith("tla: slice ")), "")
        return None, None, None, (line or "the plugin printed no slice line: " + transcript[-200:], 0)
    if not os.path.exists(os.path.join(out, "M.tla")):
        return None, None, None, ("the plugin wrote no spec: " + " | ".join(x for x in transcript.splitlines() if "rror" in x)[:300], 0)
    cfg_path = os.path.join(out, "M.cfg")
    with open(cfg_path, encoding="utf-8") as fh:
        cfg = fh.read()
    if "CHECK_DEADLOCK TRUE" not in cfg:
        return None, None, None, ("the cfg does not check deadlock: TLC would report none", 0)
    with open(cfg_path, "w", encoding="utf-8") as fh:
        fh.write(cfg.replace("CHECK_DEADLOCK TRUE", "CHECK_DEADLOCK FALSE"))
    dot = os.path.join(folder, "g.dot")
    proc = subprocess.run(["java", "-XX:+UseParallelGC", "-XX:TieredStopAtLevel=1", f"-Djava.io.tmpdir={folder}",
                           "-cp", tlc_jar, "tlc2.TLC", "-nowarning", "-workers", "1", "-metadir",
                           os.path.join(folder, "meta"), "-config", "M.cfg", "-dump", "dot", dot, "M"],
                          cwd=out, capture_output=True, text=True, check=False)
    if proc.returncode != 0 or not os.path.exists(dot):
        return None, None, None, ("TLC failed: " + proc.stdout[-300:], 0)
    with open(dot, encoding="utf-8") as fh:
        text = fh.read()
    shutil.rmtree(folder)
    ids = {}
    for m in re.finditer(r'^(-?\d+) \[label="((?:[^"\\]|\\.)*)"', text, re.MULTILINE):
        label = m.group(2).replace('\\"', '"')

        def val(var):
            v = re.search(rf"\b{var} = \(\w+ :> (\"?\w+\"?)\)", label)
            return v.group(1).strip('"') if v else None

        def num(var):
            v = val(var)
            return None if v in (None, "Undef") else int(v)

        ids[m.group(1)] = (num("Counter_n"), {"TRUE": True, "FALSE": False}.get(val("Counter_free")),
                           num("A0_t"), num("B0_t"), val("A0_run_pc"), val("B0_run_pc"))
    edges = {(a, b) for a, b in re.findall(r"^(-?\d+) -> (-?\d+)", text, re.MULTILINE)}
    sources = {a for a, _ in edges}
    states = set(ids.values())
    moves = {(ids[a], ids[b]) for a, b in edges if a != b}
    sinks = {s for k, s in ids.items() if k not in sources}
    return states, moves, sinks, (None, len(ids))


# ---------------------------------------------------------------- USE's graph
def choice_lists(step):
    """The lists of choice numbers to try for a step: every list of 0 to k numbers, k being the number of `either`
    and `with` in the step, over 1..2 for an `either` and 1..3 when the step has a `with`. USE refuses a list that
    is too short ("needs a choice"), too long ("used 1 of its 2 choices") or out of range, so only the lists that run
    the step are accepted, and each branch and element is tried."""
    k = step.stmts.count("either") + step.stmts.count("with ")
    top = 3 if "with " in step.stmts else 2
    return [c for n in range(k + 1) for c in itertools.product(range(1, top + 1), repeat=n)]


class Node(NamedTuple):
    case: int
    cmds: tuple
    state: tuple
    traces: tuple = ((), ())  # per process: the global states before each of its steps since it entered a procedure


def setup_lines(i, c):
    return ["reset", "!create c : Counter", f"!c.n := {c.n0}", f"!c.free := {str(c.free0).lower()}",
            f"!create p1 : A{i}", f"!create p2 : B{i}", "!p1.c := c", "!p2.c := c", "!p1.t := 0", "!p2.t := 0"]


def told_apart(behaviour):
    """The number of states of USE when a procedure's locals, which USE does not print, are told apart by what the
    processes can do next: two nodes with one projected state are one state when each step ends in the same state."""
    return len({(state, frozenset((t.split()[0], after) for t, after in steps))
                for (state, _), steps in behaviour.items()})


def proc_labels(case):
    return {s.label for p in case.procs for s in p.steps}


def use_graph(shell_home, cases, work):
    """Breadth-first search over USE's states, one shell run per level. A node is the projected state. Its replay is
    the shortest list of steps that reached it. From each node, `step p1` and `step p2` are run: a step is enabled
    when the process is not done and does not stay blocked, and then it moves the state."""
    model = model_text(cases, False)
    seen = [dict() for _ in cases]  # (state, traces) -> replay: the nodes of the search
    reached = [dict() for _ in cases]  # state -> replay: the projected states
    behaviour = [dict() for _ in cases]  # node -> the steps that ran from it, with the state each reached
    moves = [set() for _ in cases]
    enabled = [dict() for _ in cases]
    fails = [{"call": set(), "silent": []} for _ in cases]  # what USE said to each step: see `refusal_findings`
    errors = []
    frontier = []
    for i, c in enumerate(cases):
        root = (c.n0, c.free0, 0, 0, c.body_a[0].label, c.body_b[0].label)
        seen[i][(root, ((), ()))] = ()
        reached[i][root] = ()
        frontier.append(Node(i, (), root))
    level = 0
    while frontier:
        tasks = []
        for node in frontier:
            for p in ("p1", "p2"):
                c = cases[node.case]
                body = steps_of(c.body_a if p == "p1" else c.body_b, c)
                label = node.state[4 + (p == "p2")]
                step = next((x for x in body if x.label == label), None)
                lists = choice_lists(step) if step else [()]
                tasks += [(node, p, " ".join((p,) + tuple(map(str, ch))), len(lists) > 1) for ch in lists]
        lines = []
        for t, (node, p, text, _) in enumerate(tasks):
            lines += [f"?'T {t}'"] + setup_lines(node.case, cases[node.case]) + [f"step {q}" for q in node.cmds]
            lines += [f"step {text}", "step", "?Tuple{n = c.n, free = c.free, t1 = p1.t, t2 = p2.t}"]
        blocks = read_blocks(run_use(shell_home, model, "\n".join(lines) + "\n", work, f"use{level}"))
        frontier = []
        for t, (node, p, text, choice) in enumerate(tasks):
            i, c = node.case, cases[node.case]
            out = blocks.get(t, [])
            at = next((j for j, x in enumerate(out) if x.startswith("-> Tuple")), None)
            sep = max((j for j, x in enumerate(out) if x.startswith("Process p1 ")), default=None)
            if at is None or sep is None:
                errors.append((i, f"USE: unreadable output after {' ; '.join(node.cmds + (text,))}: {' | '.join(out)[:200]}"))
                continue
            pos = parse_listing(out[sep:at], c)
            vals = parse_tuple(out[at:at + 1])
            if isinstance(pos, str) or isinstance(vals, str):
                errors.append((i, f"USE: {pos if isinstance(pos, str) else vals}"))
                continue
            state = vals + (pos["p1"][0], pos["p2"][0])
            idx = 0 if p == "p1" else 1
            # A step with choices runs when the process leaves its label: a refused list leaves it where it was.
            ran = node.state[4 + idx] != "Done" and (pos[p][0] != node.state[4 + idx] if choice else not pos[p][1])
            behaviour[i].setdefault((node.state, node.traces), set()).add((text, state if ran else None))
            said = [x for x in out[:sep] if x.startswith("Error:")]
            if any(CALL_REFUSED in x for x in said):
                fails[i]["call"].add(p)
            elif not said and pos[p][0] != "Done":
                fails[i]["silent"].append(text)
            seen_run = enabled[i].setdefault(node.state, {})
            seen_run[p] = seen_run.get(p, False) or ran
            if ran:
                if state != node.state:
                    moves[i].add((node.state, state))
                # A procedure's locals are not in USE's state, so two histories with one projected state can differ in
                # a local. The local is set from the global state before the process's own steps in the procedure, so
                # a node is the projected state with those states of each process since it entered a procedure.
                traces = list(node.traces)
                traces[idx] = node.traces[idx] + (node.state[:4],) if state[4 + idx] in proc_labels(c) else ()
                key = (state, tuple(traces))
                reached[i].setdefault(state, node.cmds + (text,))
                if key not in seen[i]:
                    seen[i][key] = node.cmds + (text,)
                    frontier.append(Node(i, node.cmds + (text,), state, tuple(traces)))
        level += 1
    return reached, moves, enabled, errors, behaviour, fails


def read_blocks(transcript):
    blocks, cur = {}, None
    for raw in transcript.splitlines():
        line = re.sub(r"^(use> )+", "", raw.rstrip())
        m = re.match(r"-> 'T (\d+)' : String", line)
        if m:
            cur = blocks.setdefault(int(m.group(1)), [])
        elif cur is not None and line and not re.match(r"\S+\.cmd> ", line):
            cur.append(line)
    return blocks


# ---------------------------------------------------------------- the comparison
def stuck_states(enabled):
    """The states of USE where no process can step and not both are done: the deadlocks."""
    return {s for s, e in enabled.items() if (s[4] != "Done" or s[5] != "Done") and not any(e.get(p) for p in ("p1", "p2"))}


def refusal_findings(case, err, seen, moves, enabled, fails):
    """The findings for a pair of REFUSED: the slice line must remove the operations that hold the call with the code, and
    USE must fail every step that reaches the call and make no move. No finding means the two agree."""
    code, words = REFUSED[case.name.split("/")[0]]
    if err is None:
        return [f"{case.name}: the plugin kept the operations with the call, it must remove them with {code}: USE fails the call"]
    found = []
    if not (code in err and words in err):
        found.append(f"{case.name}: the slice line lacks {code} and {words!r}: {err[:200]}")
    for p in ("p1", "p2"):
        if p not in fails["call"]:
            found.append(f"{case.name}: no step of {p} reached the call and failed with the refusal USE gives")
    if fails["silent"]:
        found.append(f"{case.name}: USE ran without an error: {fails['silent'][:3]}")
    if moves or any(any(e.values()) for e in enabled.values()) or len(seen) != 1:
        found.append(f"{case.name}: USE made a move, {len(seen)} states reached")
    return found


def check_case(case, seen, moves, enabled, tla):
    states, tmoves, sinks, raw = tla
    found = []
    if case.raw is not None and raw != case.raw:
        found.append(f"{case.name}: TLC finds {raw} distinct states, the judge's count is {case.raw}")
    stuck = stuck_states(enabled)
    use_states = set(seen)
    for s in sorted(use_states - states, key=str):
        found.append(f"{case.name}: USE reaches {s} (by {' ; '.join(seen[s]) or 'no step'}), TLC has no such state")
    for s in sorted(states - use_states, key=str):
        found.append(f"{case.name}: TLC reaches {s}, USE has no such state")
    for a, b in sorted(moves - tmoves, key=str):
        found.append(f"{case.name}: USE moves {a} to {b}, TLC has no such transition")
    for a, b in sorted(tmoves - moves, key=str):
        found.append(f"{case.name}: TLC moves {a} to {b}, USE has no such transition")
    for s in sorted(stuck - sinks, key=str):
        found.append(f"{case.name}: no process of USE can step in {s}, TLC finds a step")
    for s in sorted(sinks - stuck, key=str):
        found.append(f"{case.name}: TLC reports a deadlock in {s}, a process of USE can step or both are done")
    return found


# ---------------------------------------------------------------- oclIsEnabled() against ENABLED
# Two toys of two workers p1 and p2 that share a lock and a number: `enabled/lock.use`, and `enabled/lock-fail.use`
# whose step Rel assigns through an undefined link, so USE fails the step and undoes it. The generated spec stops TLC
# there with a message, so the states of that toy come from the steps that ENABLED reads, W_run_can. A state is
# (pc1, pc2, n, free, enabled p1, enabled p2). USE's side reads `p.oclIsEnabled()` in each state of a breadth-first
# search. TLC's side runs the generated spec with a `Row` invariant that prints the state and the values of the
# invariants EnP1 and EnP2, which the plugin lowers to `ENABLED W_run_can(w)`. The two sets of states must be equal.
ENABLED_MODELS = {"enabled-lock": ("lock.use", 9, None),
                  "enabled-lock-fail": ("lock-fail.use", 5, "W::run: the object of the assignment to Lock::free is undefined")}
CAN_SPEC = "CanSpec == Init /\\ [][\\E r \\in W : W_run_can(r)]_vars"
ENABLED_GUARDS = {"self.l.free": "Acq"}  # the step that opens with this await, for `blocked at await G`
CRIT_CHOICES = ((1, 1), (1, 2), (1, 3), (2,))  # the lists that can run Crit: branch 1 with each element, or branch 2
ENABLED_SETUP = ["reset", "!create l : Lock", "!l.free := true", "!l.n := 0", "!create p1 : W", "!p1.l := l",
                 "!p1.id := 'p1'", "!create p2 : W", "!p2.l := l", "!p2.id := 'p2'"]
ENABLED_QUERY = "?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled(), n = l.n, free = l.free}"
PROBE = """PcOf(i) == W_run_pc[CHOOSE w \\in W : W_id[w] = i]
TheLock == CHOOSE l \\in Lock : TRUE
Row == PrintT(<<PcOf("p1"), PcOf("p2"), Lock_n[TheLock], Lock_free[TheLock], EnP1, EnP2>>)
===="""


def enabled_use_states(home, model, work, tag):
    """(rows, errors): the states of USE's graph with the two oclIsEnabled() values, by a search that runs one shell
    per level. A step is a move when the process leaves its label: a refused list leaves it where it was."""
    root = ("Acq", "Acq", 0, True)
    seen = {root}
    values = {}
    errors = []
    frontier = [((), root)]
    level = 0
    while frontier:
        tasks = [] if level else [((), root)]
        for cmds, state in frontier if level else []:
            for p, i in (("p1", 0), ("p2", 1)):
                if state[i] != "Done":
                    for choice in (CRIT_CHOICES if state[i] == "Crit" else ((),)):
                        tasks.append((cmds + (" ".join((p,) + tuple(map(str, choice))),), state))
        lines = []
        for t, (cmds, _) in enumerate(tasks):
            lines += [f"?'T {t}'"] + ENABLED_SETUP + [f"step {c}" for c in cmds] + ["step", ENABLED_QUERY]
        blocks = read_blocks(run_use(home, model, "\n".join(lines) + "\n", work, f"{tag}{level}"))
        frontier = []
        for t, (cmds, before) in enumerate(tasks):
            out = blocks.get(t, [])
            at = next((j for j, x in enumerate(out) if x.startswith("-> Tuple")), None)
            sep = max((j for j, x in enumerate(out) if x.startswith("Process p1 ")), default=None)
            if at is None or sep is None:
                errors.append(f"USE: unreadable output after {' ; '.join(cmds)}: {' | '.join(out)[:200]}")
                continue
            labels = []
            for line in out[sep:at]:
                m = re.fullmatch(r"Process p[12] (?:at label (\w+)|blocked at await (.+?)|is (done))\.", line)
                if m:
                    label, guard, done = m.groups()
                    labels.append("Done" if done else label or ENABLED_GUARDS.get(guard))
            m = re.match(r"-> Tuple\{p1=(\w+),p2=(\w+),n=(-?\d+),free=(\w+)\}", out[at])
            if len(labels) != 2 or None in labels or not m:
                errors.append(f"USE: cannot read the state after {' ; '.join(cmds)}: {' | '.join(out)[:200]}")
                continue
            state = (labels[0], labels[1], int(m.group(3)), m.group(4) == "true")
            row = state + (m.group(1) == "true", m.group(2) == "true")
            if values.setdefault(state, row) != row:
                errors.append(f"USE: the state {state} has two oclIsEnabled() values: {values[state][4:]} and {row[4:]}")
            if cmds and state != before and state not in seen:
                seen.add(state)
                frontier.append((cmds, state))
        frontier = frontier or ([((), root)] if level == 0 else [])
        level += 1
    return set(values.values()), errors


def enabled_tla_rows(home, tlc_jar, model, work, tag, refused):
    """(rows, distinct states, error): the rows that TLC prints with the probe on the spec the plugin generates. refused:
    the message with which TLC must stop on the generated Spec, or None. The rows then come from CanSpec."""
    folder = os.path.join(work, tag)
    os.makedirs(folder)
    out = os.path.join(folder, "out")
    transcript = run_use(home, model, f"tla {out}\n", folder, "gen")
    tla, cfg_path = os.path.join(out, "Lock.tla"), os.path.join(out, "Lock.cfg")
    if not os.path.exists(tla):
        return None, 0, "the plugin wrote no spec: " + " | ".join(x for x in transcript.splitlines() if "rror" in x)[:300]
    with open(tla, encoding="utf-8") as fh:
        spec = fh.read().rstrip().removesuffix("====").rstrip()
    with open(tla, "w", encoding="utf-8") as fh:
        fh.write(spec + ("\n" + CAN_SPEC if refused else "") + "\n" + PROBE + "\n")
    with open(cfg_path, encoding="utf-8") as fh:
        cfg = [x.replace("CHECK_DEADLOCK TRUE", "CHECK_DEADLOCK FALSE") for x in fh.read().splitlines()
               if not x.startswith("INVARIANT")]
    with open(cfg_path, "w", encoding="utf-8") as fh:
        fh.write("\n".join(cfg) + "\nINVARIANT Row\n")

    def tlc():
        return subprocess.run(["java", "-XX:+UseParallelGC", "-XX:TieredStopAtLevel=1", f"-Djava.io.tmpdir={folder}", "-cp",
                               tlc_jar, "tlc2.TLC", "-nowarning", "-workers", "1", "-metadir", os.path.join(folder, "meta"),
                               "-config", "Lock.cfg", "Lock"], cwd=out, capture_output=True, text=True, check=False)

    proc = tlc()
    if refused:
        if f'"{refused}"' not in proc.stdout:
            return None, 0, f"TLC does not report the step that USE refuses ({refused}): " + proc.stdout[-300:]
        with open(cfg_path, "w", encoding="utf-8") as fh:
            fh.write("\n".join(cfg).replace("SPECIFICATION Spec", "SPECIFICATION CanSpec") + "\nINVARIANT Row\n")
        proc = tlc()
    count = re.search(r"(\d+) distinct states found", proc.stdout)
    rows = set()
    for line in proc.stdout.splitlines():
        m = re.fullmatch(r'<<"(\w+)", "(\w+)", (-?\d+), (TRUE|FALSE), (TRUE|FALSE), (TRUE|FALSE)>>', line.strip())
        if m:
            a, b, n, free, e1, e2 = m.groups()
            rows.add((a, b, int(n), free == "TRUE", e1 == "TRUE", e2 == "TRUE"))
    if proc.returncode != 0 or not count or not rows:
        return None, 0, "TLC failed: " + proc.stdout[-300:]
    shutil.rmtree(folder)
    return rows, int(count.group(1)), None


def enabled_case(name, home, tlc_jar, work):
    """(findings, states) for one toy: the rows of USE and of TLC, with the two values of oclIsEnabled(), are equal."""
    file, count, refused = ENABLED_MODELS[name]
    with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "enabled", file), encoding="utf-8") as fh:
        model = fh.read()
    states, errors = enabled_use_states(home, model, work, name)
    rows, distinct, err = enabled_tla_rows(home, tlc_jar, model, work, name + "-tla", refused)
    if errors or err:
        return [f"{name}: {e}" for e in errors[:5]] + ([f"{name}: {err}"] if err else []), 0
    found = [f"{name}: TLC has {distinct} distinct states, the judge's count is {count}"] if distinct != count else []
    found += [f"{name}: USE has {r}, TLC has no such row" for r in sorted(states - rows, key=str)]
    found += [f"{name}: TLC has {r}, USE has no such row" for r in sorted(rows - states, key=str)]
    return found, len(states)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("use_home")
    ap.add_argument("plugin_jar")
    ap.add_argument("tlc_jar")
    ap.add_argument("--jobs", type=int, default=2)
    ap.add_argument("--keep")
    ap.add_argument("--only")
    args = ap.parse_args()
    for p in (args.use_home, args.plugin_jar, args.tlc_jar):
        if not os.path.exists(p):
            print(f"missing input: {p}")
            return 2
    cases = case_list(args.only)
    toys = [n for n in ENABLED_MODELS if args.only in (None, n, "enabled")]
    work = os.path.abspath(args.keep) if args.keep else tempfile.mkdtemp(prefix="process-")
    os.makedirs(work, exist_ok=True)
    home = scratch_home(os.path.abspath(args.use_home), os.path.abspath(args.plugin_jar), work, "main")
    try:
        if cases:
            seen, moves, enabled, errors, behaviour, fails = use_graph(home, cases, work)
        else:
            seen, moves, enabled, errors, behaviour, fails = [], [], [], [], [], []
        if errors:
            for i, e in errors[:5]:
                print(f"FAIL {cases[i].name}: {e}")
            return 2

        def one(i):
            return i, tla_graph(home, os.path.abspath(args.tlc_jar), work, cases[i], f"c{i}")

        findings = []
        with ThreadPoolExecutor(max_workers=args.jobs) as pool:
            for i, (states, tmoves, sinks, (err, raw)) in pool.map(one, range(len(cases))):
                if cases[i].name.split("/")[0] in REFUSED:
                    f = refusal_findings(cases[i], err, seen[i], moves[i], enabled[i], fails[i])
                    findings += f
                    if not f:
                        code = REFUSED[cases[i].name.split("/")[0]][0]
                        print(f"{cases[i].name}: the plugin removes the operations with {code} and USE fails every call")
                elif err:
                    findings.append(f"{cases[i].name}: {err}")
                else:
                    findings += check_case(cases[i], seen[i], moves[i], enabled[i], (states, tmoves, sinks, raw))
                    if cases[i].raw is not None:
                        if told_apart(behaviour[i]) != cases[i].raw:
                            findings.append(f"{cases[i].name}: USE reaches {told_apart(behaviour[i])} states once told apart, "
                                            f"the judge's count is {cases[i].raw}")
                        print(f"{cases[i].name}: USE reaches {len(seen[i])} states of the projection and {told_apart(behaviour[i])} "
                              f"once told apart by what each process can do next, TLC {raw} distinct states ({len(states)} "
                              f"after the projection)")
        toy_states = 0
        with ThreadPoolExecutor(max_workers=args.jobs) as pool:
            for name, (f, states) in zip(toys, pool.map(lambda n: enabled_case(n, home, os.path.abspath(args.tlc_jar), work), toys)):
                findings += f
                toy_states += states
                if not f:
                    print(f"{name}: oclIsEnabled() equals ENABLED in all {states} states")
        total = sum(len(s) for s in seen)
        if findings:
            print("\n".join(findings[:40]))
            print(f"FAIL {len(findings)} findings in {len(cases) + len(toys)} cases")
            return 1
        edges = sum(len(m) for m in moves)
        stuck = sum(len(stuck_states(e)) for e in enabled)
        print(f"PASS {len(cases) + len(toys)} cases, {total + toy_states} states, {edges} transitions and {stuck} deadlock states in USE's graphs")
        return 0
    finally:
        shutil.rmtree(home, ignore_errors=True)
        if not args.keep:
            shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
