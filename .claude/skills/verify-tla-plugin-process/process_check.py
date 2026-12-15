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


class Case(NamedTuple):
    """Process p1 of class A runs `body_a`, process p2 of class B runs `body_b`, over one Counter c."""
    name: str
    body_a: tuple
    body_b: tuple
    n0: int
    free0: bool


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
PAIRS = [("race", RACE, RACE), ("locked", LOCKED, LOCKED), ("locked-race", LOCKED, RACE), ("wait", WAIT, WAIT),
         ("wait-open", WAIT, OPEN), ("goto-loop", LOOP, LOOP), ("await-loop", AWLOOP, AWLOOP),
         ("await-loop-goto", AWLOOP, LOOP), ("two-awaits", TWOAW, TWOAW), ("atomic-race", ATOMIC, RACE),
         ("either", EITHER, EITHER), ("either-race", EITHER, RACE), ("with", WITH, WITH), ("with-either", WITH, EITHER),
         ("with-wide-race", WIDE, RACE), ("nested", NESTED, NESTED), ("nested-open", NESTED, OPEN)]
STARTS = ((0, False), (0, True), (1, True))  # (n, free) at the start


def case_list(only=None):
    return [Case(f"{name}/n={n0}/free={str(f0).lower()}", a, b, n0, f0) for name, a, b in PAIRS
            if only in (None, name) for n0, f0 in STARTS]


# ---------------------------------------------------------------- the model text
def body_text(body):
    return ";\n    ".join(f"label {s.label}: " + (f"await {s.guard}; " if s.guard else "") + s.stmts for s in body)


def process_class(name, body):
    return (f"@tla(objects=\"1\")\nclass {name}\nattributes\n  c : Counter\n  t : Integer\noperations\n"
            f"  process run()\n  begin\n    {body_text(body)}\n  end\nend\n\n")


def model_text(cases, with_world):
    """One model for every case: classes A<i> and B<i> for case i, and one Counter. The plugin reads each case
    alone (with a World::setup that builds the objects), the shell reads all of them and builds objects by commands."""
    text = "@tla(init=\"World::setup\")\nmodel M\n\n" if with_world else "model M\n\n"
    if with_world:
        c = cases[0]
        text += ("@tla(objects=\"1\")\nclass World\noperations\n  setup()\n  begin\n    declare c : Counter, p : A0, q : B0;\n"
                 f"    c := new Counter;\n    c.n := {c.n0};\n    c.free := {str(c.free0).lower()};\n    p := new A0;\n"
                 "    p.c := c;\n    p.t := 0;\n    q := new B0;\n    q.c := c;\n    q.t := 0\n  end\nend\n\n")
    text += "@tla(objects=\"1\")\nclass Counter\nattributes\n  n : Integer\n  free : Boolean\nend\n\n"
    for i, c in enumerate(cases):
        text += process_class(f"A{i}", c.body_a) + process_class(f"B{i}", c.body_b)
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
                        mpath, cpath], stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=900)
    return r.stdout + r.stderr


# ---------------------------------------------------------------- the projection
# A state is (n, free, t1, t2, pc1, pc2): the attributes of c, the attribute t of each process, and the position of
# each process. USE says a position as `at label L`, `blocked at await G` or `is done`. The position of a blocked
# process is the label of the step that opens with the await G: the step is not run, so USE and the spec stay at its
# label. The projection reads G from the body of the case, which the model text came from, not from the plugin.
# TLC's position is the value of the pc variable of the process: a label, or "Done".

def label_of(body, listing_position):
    kind, text = listing_position
    if kind == "done":
        return "Done"
    if kind == "at":
        return text
    steps = [s.label for s in body if s.guard == text]
    return steps[0] if steps else f"?await {text}"


def parse_listing(lines, case):
    """The positions of p1 and p2 from the lines of a bare `step`, or a string saying why not."""
    pos = {}
    for line in lines:
        m = re.fullmatch(r"Process (p[12]) (?:at label (\w+)|blocked at await (.+?)|is (done))\.", line)
        if not m:
            return f"unexpected listing line {line!r}"
        pid, label, guard, done = m.groups()
        body = case.body_a if pid == "p1" else case.body_b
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
    """(states, edges, sinks, error) of TLC's graph of the spec that the plugin generates for the case."""
    folder = os.path.join(work, tag)
    os.makedirs(folder)
    out = os.path.join(folder, "out")
    transcript = run_use(shell_home, model_text([case], True), f"tla {out}\n", folder, "gen")
    if not os.path.exists(os.path.join(out, "M.tla")):
        return None, None, None, "the plugin wrote no spec: " + " | ".join(x for x in transcript.splitlines() if "rror" in x)[:300]
    cfg_path = os.path.join(out, "M.cfg")
    with open(cfg_path, encoding="utf-8") as fh:
        cfg = fh.read()
    if "CHECK_DEADLOCK TRUE" not in cfg:
        return None, None, None, "the cfg does not check deadlock: TLC would report none"
    with open(cfg_path, "w", encoding="utf-8") as fh:
        fh.write(cfg.replace("CHECK_DEADLOCK TRUE", "CHECK_DEADLOCK FALSE"))
    dot = os.path.join(folder, "g.dot")
    proc = subprocess.run(["java", "-XX:+UseParallelGC", "-XX:TieredStopAtLevel=1", f"-Djava.io.tmpdir={folder}",
                           "-cp", tlc_jar, "tlc2.TLC", "-nowarning", "-workers", "1", "-metadir",
                           os.path.join(folder, "meta"), "-config", "M.cfg", "-dump", "dot", dot, "M"],
                          cwd=out, capture_output=True, text=True, check=False)
    if proc.returncode != 0 or not os.path.exists(dot):
        return None, None, None, "TLC failed: " + proc.stdout[-300:]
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
    return states, moves, sinks, None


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


def setup_lines(i, c):
    return ["reset", "!create c : Counter", f"!c.n := {c.n0}", f"!c.free := {str(c.free0).lower()}",
            f"!create p1 : A{i}", f"!create p2 : B{i}", "!p1.c := c", "!p2.c := c", "!p1.t := 0", "!p2.t := 0"]


def use_graph(shell_home, cases, work):
    """Breadth-first search over USE's states, one shell run per level. A node is the projected state. Its replay is
    the shortest list of steps that reached it. From each node, `step p1` and `step p2` are run: a step is enabled
    when the process is not done and does not stay blocked, and then it moves the state."""
    model = model_text(cases, False)
    seen = [dict() for _ in cases]
    moves = [set() for _ in cases]
    enabled = [dict() for _ in cases]
    errors = []
    frontier = []
    for i, c in enumerate(cases):
        root = (c.n0, c.free0, 0, 0, c.body_a[0].label, c.body_b[0].label)
        seen[i][root] = ()
        frontier.append(Node(i, (), root))
    level = 0
    while frontier:
        tasks = []
        for node in frontier:
            for p in ("p1", "p2"):
                c = cases[node.case]
                body = c.body_a if p == "p1" else c.body_b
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
            seen_run = enabled[i].setdefault(node.state, {})
            seen_run[p] = seen_run.get(p, False) or ran
            if ran:
                if state != node.state:
                    moves[i].add((node.state, state))
                if state not in seen[i]:
                    seen[i][state] = node.cmds + (text,)
                    frontier.append(Node(i, node.cmds + (text,), state))
        level += 1
    return seen, moves, enabled, errors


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


def check_case(case, seen, moves, enabled, tla):
    states, tmoves, sinks = tla
    found = []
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
    work = os.path.abspath(args.keep) if args.keep else tempfile.mkdtemp(prefix="process-")
    os.makedirs(work, exist_ok=True)
    home = scratch_home(os.path.abspath(args.use_home), os.path.abspath(args.plugin_jar), work, "main")
    try:
        seen, moves, enabled, errors = use_graph(home, cases, work)
        if errors:
            for i, e in errors[:5]:
                print(f"FAIL {cases[i].name}: {e}")
            return 2

        def one(i):
            return i, tla_graph(home, os.path.abspath(args.tlc_jar), work, cases[i], f"c{i}")

        findings = []
        with ThreadPoolExecutor(max_workers=args.jobs) as pool:
            for i, (states, tmoves, sinks, err) in pool.map(one, range(len(cases))):
                if err:
                    findings.append(f"{cases[i].name}: {err}")
                else:
                    findings += check_case(cases[i], seen[i], moves[i], enabled[i], (states, tmoves, sinks))
        total = sum(len(s) for s in seen)
        if findings:
            print("\n".join(findings[:40]))
            print(f"FAIL {len(findings)} findings in {len(cases)} cases")
            return 1
        edges = sum(len(m) for m in moves)
        stuck = sum(len(stuck_states(e)) for e in enabled)
        print(f"PASS {len(cases)} cases, {total} states, {edges} transitions and {stuck} deadlock states in USE's graphs")
        return 0
    finally:
        shutil.rmtree(home, ignore_errors=True)
        if not args.keep:
            shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
