"""Checks that a process or a call reaches in the generated TLA+ the states that it reaches in USE, whatever names its
labels, locals, parameters, iterators, operations and attributes have.

Usage: python3 -I names_check.py <USE home> <plugin jar> <tla2tools.jar> [--jobs N] [--keep DIR] [--seeds FIRST-LAST]

Each seed makes one model: one or two objects that run a `process`, or one call of an operation with `calls="1"`. The
names come from one small set, so that they meet each other and the names that the plugin makes. USE runs every
schedule and every choice step by step, with no merge of states, because USE does not print a local. TLC dumps the
graph of the generated spec. A seed from 1000 on makes a call whose labelled body assigns its parameters, some of them
an undefined value, and reads them in conditions. A run fails on:
  STATE    the values of the attributes that USE and the spec reach differ (the last state of a run, for a call)
  ENDS     the states where nothing can step differ, or a run that ends in one is blocked in the other
  SILENT   USE fails a step and TLC does not stop
  STOPPED  TLC stops and USE does not fail a step
  REFUSED  the plugin writes no spec or leaves something out of it, other than a call that ends a procedure body
  UNREADABLE the run gives nothing to compare
It also fails when it compares fewer models, states, ends or calls of the second kind than the floors of the committed
batch, so it cannot pass by comparing nothing. The committed batch is fixed: the seeds below and no clock or unseeded
randomness. SKILL.md has the grammar.
"""
import argparse
import os
import random
import re
import shutil
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor

BATCH = (0, 119)
# The seeds of the calls whose body assigns its parameters, see Assigned.
ASSIGNED = (1000, 1039)
FLOOR_ASSIGNED = 38
FLOOR_MODELS = 144
FLOOR_STATES = 720
FLOOR_ENDS = 204
NAMES = ["Done", "Idle", "pc", "next", "x", "v", "self_", "stack", "r", "await_1", "await_2", "run", "go", "a", "o",
         "s", "i", "Terminating", "C_y", "P_run_pc", "P"]
# A run is compared up to this many steps and this many states of a level.
BOUND, WIDTH = 16, 700
TLC_SECONDS = 60
# The plugin refuses a call that ends the body of a procedure, with this line.
TAIL_CALL = "a call that ends the body of the procedure"
# USE stops with an internal error on a step that reads a local that no earlier step of the run gave a value.
USE_INTERNAL = "INTERNAL ERROR"


class Generator:
    def __init__(self, seed):
        self.rnd = random.Random(seed)
        self.call = self.rnd.random() < .3
        self.two = not self.call and self.rnd.random() < .25
        self.query = self.rnd.random() < .25

    def pick(self, xs):
        return self.rnd.choice(xs)

    def E(self, s, d=1):
        """An Integer. s holds the locals and the parameters in reach."""
        rnd = self.rnd
        if d == 0 or rnd.random() < .4:
            return self.pick(["self.y", "self.z", "1", "2", "-1"] + s * 3)
        if self.query and rnd.random() < .3:
            return f"self.q({self.E(s, 0)})"
        if rnd.random() < .15:
            v = self.pick(NAMES)
            return f"(let {v} : Integer = {self.E(s, d - 1)} in {self.E([z for z in s if z != v] + [v], d - 1)})"
        return f"({self.E(s, d - 1)} {self.pick('+-')} {self.E(s, d - 1)})"

    def G(self, s):
        if self.rnd.random() < .2:
            v = self.pick(NAMES)
            inner = [z for z in s if z != v] + [v]
            return (f"Set{{1, {self.E(s, 0)}}}->{self.pick(['exists', 'forAll'])}({v} | "
                    f"{v} {self.pick(['<', '=', '>'])} {self.E(inner, 0)})")
        return f"{self.E(s)} {self.pick(['<', '<=', '>', '=', '<>'])} {self.E(s, 0)}"

    def simple(self, s, own):
        r = self.rnd.random()
        if own and r < .45:
            return f"{self.pick(own)} := {self.E(s, 2)}"
        if r < .9:
            return f"self.{self.pick('yyz')} := {self.E(s, 2)}"
        return f"if {self.G(s)} then self.y := {self.E(s)} else self.z := {self.E(s)} end"

    def steps(self, s, own, procs, n, process):
        """n labelled steps. The first step gives each local a value and no await reads a local, because of
        USE_INTERNAL. A goto goes back only under a test on w, which every step counts up."""
        rnd, labels, out = self.rnd, self.rnd.sample(NAMES, n), []
        fields = [z for z in s if z not in own]
        for i, label in enumerate(labels):
            st = []
            if not self.call and rnd.random() < .2:
                st.append(f"await {self.G(fields)}")
            st.append("self.w := self.w + 1")
            if i == 0:
                st += [f"{z} := {self.E([y for y in s if y not in own])}" for z in own]
            st += [self.simple(s, own) for _ in range(rnd.randint(0, 2))]
            r = rnd.random()
            if self.call and rnd.random() < .25:
                st.append(f"await {self.G(fields)}")
                st.append(self.simple(s, own))
            elif process and r < .15:
                v = self.pick(NAMES)
                inner = [z for z in s if z != v] + [v]
                body = self.simple(inner, [z for z in own if z != v])
                st.append(f"with {v} in Set{{{self.E(s, 0)}, 2}} do {body}; self.y := {v} end")
            elif process and r < .25:
                st.append(f"either {self.simple(s, own)} | {self.simple(s, own)} end")
            elif r < .4:
                st.append(f"if self.w < 4 and {self.G(s)} then goto {self.pick(labels)} end")
            elif procs and r < .75:
                name, params = self.pick(procs)
                # A nested argument makes the plugin name its parts, in the precondition of the callee and in the call.
                st.append(f"self.{name}({', '.join(self.E(s, 2) for _ in params)})")
            out.append((label, st))
        return out

    def operation(self, name, params, procs, n, process):
        own = self.rnd.sample([z for z in NAMES if z not in params], self.rnd.randint(0, 2))
        pre = self.G(params) if params and self.rnd.random() < (.3 if process or self.call else .6) else ""
        return {"name": name, "params": params, "own": own, "pre": pre,
                "steps": self.steps(params + own, own, procs, n, process)}

    def model(self):
        rnd = self.rnd
        name = self.pick(["run", "run", "next", "pc", "Done"])
        others = [z for z in ["go", "hop", "next", "pc", "self_"] if z != name]
        procs, operations = [], []
        if not self.call:
            for proc in rnd.sample(others, rnd.randint(0, 2)):
                params = rnd.sample(NAMES, rnd.randint(0, 2))
                operations.append(self.operation(proc, params, list(procs), rnd.randint(1, 2), False))
                procs.append((proc, params))
        args = rnd.sample([z for z in NAMES if z not in ("P", "self_")], rnd.randint(0, 2)) if self.call else []
        steps = rnd.randint(1, 2) if self.two else rnd.randint(1, 4)
        operations.append(self.operation(name, args, procs, steps, not self.call))
        attributes = [f"{name}_pc", f"{name}_next", f"{name}_x", f"{name}_stack", f"{name}_Done", "go", "q_"]
        return {"call": self.call, "two": self.two, "args": args, "operations": operations,
                "extra": rnd.sample(attributes, rnd.randint(0, 2))}


class Assigned:
    """A call whose labelled body assigns its parameters, some of them a value that is undefined, and reads them in
    conditions, in the same step and in later ones. Every outcome of a condition adds a digit to y, so a parameter that
    is read as another value changes the last state."""

    def __init__(self, seed):
        self.rnd = random.Random(seed)

    def assign(self, p, flag):
        if flag:
            return f"{p} := {self.rnd.choice(['self.f', 'self.f', 'self.u > 1', 'not ' + p, 'true'])}"
        return f"{p} := {self.rnd.choice(['self.u', 'self.u', 'self.y', p + ' + 1', p + ' + self.u', '2'])}"

    def condition(self, p, flag):
        if flag:
            return self.rnd.choice([p, f"not {p}", f"{p} = false", f"{p} <> true", f"{p}.isUndefined()",
                                    f"{p} and self.w > 0", f"{p} or self.w > 9", f"{p} implies self.w > 9"])
        return self.rnd.choice([f"{p} < 2", f"{p} = 1", f"{p} <> 1", f"{p}.isUndefined()", f"not ({p}.isUndefined())",
                                f"{p} = self.u", f"{p} + 1 > 2"])

    def read(self, p, flag):
        c = self.condition(p, flag)
        if self.rnd.random() < .7:
            return f"self.y := self.y * 10 + (if {c} then 1 else 2 endif)"
        return f"if {c} then self.z := self.z * 10 + 3 else self.z := self.z * 10 + 4 end"

    def model(self):
        rnd = self.rnd
        names = rnd.sample([z for z in NAMES if z not in ("P", "self_")], 7)
        operation, args, labels = names[0], names[1:1 + rnd.randint(1, 2)], names[3:3 + rnd.randint(2, 3)]
        flags = [z for z in args if rnd.random() < .6]
        steps = []
        for i, label in enumerate(labels):
            st = ["self.w := self.w + 1"]
            for _ in range(rnd.randint(1, 2)):
                p = rnd.choice(args)
                if i < len(labels) - 1 and rnd.random() < .6:
                    st.append(self.assign(p, p in flags))
                else:
                    st.append(self.read(p, p in flags))
            if i == len(labels) - 1:
                st += [self.read(p, p in flags) for p in args]
                st += [f"self.z := {p}" for p in args if p not in flags and rnd.random() < .5]
            steps.append((label, st))
        return {"call": True, "two": False, "args": args, "flags": flags, "assigned": True, "extra": [],
                "operations": [{"name": operation, "params": args, "own": [], "pre": "", "steps": steps}]}


def generate(seed):
    return (Assigned if seed >= ASSIGNED[0] else Generator)(seed).model()


def settings(m, parameter):
    """The values that the setting of a parameter of the call gives."""
    return ("true", "false") if parameter in m.get("flags", ()) else ("1", "2")


def render(m):
    text = ""
    for i, op in enumerate(m["operations"]):
        main = i == len(m["operations"]) - 1
        if main and m["call"]:
            text += "  @tla(calls=\"1\"" + "".join(f", param_{z}=\"{' '.join(settings(m, z))}\"" for z in m["args"]) + ")\n"
        head = "process " if main and not m["call"] else ""
        params = ", ".join(z + (" : Boolean" if z in m.get("flags", ()) else " : Integer") for z in op["params"])
        declare = f"    declare {', '.join(z + ' : Integer' for z in op['own'])};\n" if op["own"] else ""
        body = ";\n    ".join(f"label {label}: " + "; ".join(st) for label, st in op["steps"])
        pre = f"\n    pre ok: {op['pre']}" if op["pre"] else ""
        text += f"  {head}{op['name']}({params})\n  begin\n{declare}    {body}\n  end{pre}\n\n"
    extra = "".join(f"  {z} : Integer init: 7\n" for z in m["extra"])
    if m.get("assigned"):
        extra += "  u : Integer\n  f : Boolean\n"  # no statement gives them a value
    setup = "p := new P; " if m["two"] else ""
    return f"""@tla(init="World::setup", invariants="every-state")
model M

@tla(objects="1")
class World
operations
  setup()
  begin
    declare p : P;
    {setup}p := new P
  end
end

@tla(objects="{2 if m['two'] else 1}")
class P
attributes
  y : Integer init: 0
  z : Integer init: 1
  w : Integer init: 0
{extra}operations
  q(n : Integer) : Integer = n + 1
    pre small: n < 2
{text}end

constraints
context P inv Fine: true
"""


class Run:
    def __init__(self, home, tlc_jar, folder, text):
        self.home, self.jar, self.folder = home, tlc_jar, folder
        shutil.rmtree(folder, ignore_errors=True)
        os.makedirs(folder)
        self.write("m.use", text)

    def write(self, name, text):
        with open(os.path.join(self.folder, name), "w", encoding="utf-8") as fh:
            fh.write(text)

    def java(self, args, cwd, timeout=300):
        r = subprocess.run(["java", "-XX:TieredStopAtLevel=1", "-Djava.io.tmpdir=" + self.folder] + args, cwd=cwd,
                           stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, stdin=subprocess.DEVNULL,
                           timeout=timeout)
        return r.stdout  # an error of USE stays at the command that it answers

    def use(self, name, commands):
        self.write(name + ".cmd", commands)
        out = self.java(["-jar", os.path.join(self.home, "lib", "use-gui.jar"), "-H=" + self.home, "-nogui", "-nr",
                         os.path.join(self.folder, "m.use"), os.path.join(self.folder, name + ".cmd")], self.folder)
        self.write(name + ".txt", out)
        return out


def num(value):
    return "Undef" if value in ("null", "Undefined", "Undef") else value


class Skip(Exception):
    """The model has nothing to compare: the reason."""


def level(run, m, objects, words):
    """For each list of commands: what USE prints for the last one, the state after it and the listing of the
    processes."""
    commands = ""
    for word in words:
        commands += "reset\n" + "".join(f"!create {o} : P\n" for o in objects) + "".join(c + "\n" for c in word[:-1])
        # `c` ends the pause after a false precondition.
        commands += "?'MARK'\n" + (word[-1] + "\nc\n" if word else "")
        commands += "?'STATE'\n" + "".join(f"?{o}.{a}\n" for o in objects for a in "yzw") + ("" if m["call"] else "step\n")
    out = run.use("u", commands)
    if USE_INTERNAL in out:
        raise Skip("USE has an internal error")
    parts = re.split(r"-> 'MARK' : String", out)[1:]
    if len(parts) != len(words):
        raise Skip("USE refuses the model: " + out[-300:])
    result = []
    for part in parts:
        said, _, rest = part.partition("-> 'STATE' : String")
        rest = rest.split("reset\n")[0]
        values = tuple(num(v) for v in re.findall(r"^-> (\S+) : ", rest, re.M)[:3 * len(objects)])
        result.append((said, values, rest))
    return result


def explore(run, m):
    """The states that USE reaches, the states where nothing steps with True for a finished run, and whether USE fails a
    step."""
    objects = ["p1", "p2"] if m["two"] else ["p1"]
    root = level(run, m, objects, [()])
    first = root[0][1]
    if m["call"]:
        names = m["args"]
        combos = [()]
        for name in names:
            combos = [c + (a,) for c in combos for a in settings(m, name)]
        name = m["operations"][-1]["name"]
        runs = level(run, m, objects, [(f"!p1.{name}({', '.join(c)})",) for c in combos])
        ran = [(said, values) for said, values, _ in runs if values and values != first]
        ends = {(values, ("blocked at await" not in said,)) for said, values in ran}
        # A call that a precondition refuses never starts, so its record stays idle: an end where nothing ran.
        return ({values for _, values in ran} or {first}, ends or {(first, (False,))},
                any("operation call `P::q(" in said for said, _, _ in runs))
    states, ends, failed, front, depth = {first}, set(), False, [((), first, root[0][2])], 0
    while front:
        depth += 1
        if depth > BOUND or len(front) > WIDTH:
            raise Skip("too long")
        words = [(word, f"step {o}{choice}") for word, _, _ in front for o in objects for choice in ("", " 1", " 2")]
        result = level(run, m, objects, [word + (c,) for word, c in words])
        stepped, following = set(), []
        for (word, command), (said, values, rest) in zip(words, result):
            before = next(v for w, v, _ in front if w == word)
            if values == before or not values:  # every step counts w up, so this one did not run
                # A query that USE refuses is an error, and it hides the objects. A refused procedure call waits.
                failed = failed or "operation call `P::q(" in said
                continue
            stepped.add(word)
            states.add(values)
            following.append((word + (command,), values, rest))
        for word, values, rest in front:
            if word not in stepped:
                ends.add((values, tuple(bool(re.search(rf"Process {o} is done", rest)) for o in objects)))
        front = following
    return states, ends, failed


def graph(run, m, spec):
    """The states of TLC's graph of the spec and the states with no step to another, each with True for a finished
    object."""
    pc = re.search(r"\\A r \\in [^:]*: (\S+?)\[r\] = \"(.*?)\"\) /\\ UNCHANGED", spec)
    if not pc:
        raise Skip("unreadable: no Terminating in the spec")

    def row(variable, label):
        found = re.search(rf"(?<!\w){re.escape(variable)} = (\(.*?\)|<<.*?>>|\[.*?\])(?:\\n|\n|$)", label)
        values = {}
        if found:
            values = dict(re.findall(r"(\w+) :> (\"[^\"]*\"|-?\w+)", found.group(1)))
            values = values or dict(enumerate(re.findall(r"\"[^\"]*\"|-?\w+", found.group(1)), 1))
        return [values[k] for k in sorted(values, key=str)]

    with open(os.path.join(run.folder, "g.dot"), encoding="utf-8") as fh:
        dot = fh.read()
    objects, nodes = 2 if m["two"] else 1, {}
    for node, label in re.findall(r'^(-?\d+) \[label="((?:[^"\\]|\\.)*)"', dot, re.M):
        label = label.replace('\\"', '"').replace("\\\\", "\\")
        y, z, w, at = (row(v, label) for v in ("P_y", "P_z", "P_w", pc.group(1)))
        nodes[node] = (tuple(v for k in range(objects) for v in (y[k], z[k], w[k])),
                       tuple(p.strip('"') == pc.group(2) for p in at))
    leaving = {a for a, b in re.findall(r"^(-?\d+) -> (-?\d+)", dot, re.M) if a != b}
    return {v for v, _ in nodes.values()}, {nodes[n] for n in nodes if n not in leaving}


def judge(home, tlc_jar, folder, m):
    """(finding or None, counts) of one model. A finding is (kind, detail)."""
    run = Run(home, tlc_jar, folder, render(m))
    try:
        states, ends, failed = explore(run, m)
        said = run.use("t", f"tla {folder}/out\n")
        module = os.path.join(folder, "out", "M.tla")
        if not os.path.exists(module) or "removed=none" not in said:
            if TAIL_CALL in said:
                return None, {"refused": 1}
            return ("REFUSED", " | ".join(re.findall(r"tla: (?:slice )?(.*)", said))[:400] or said[-400:]), {}
        with open(module, encoding="utf-8") as fh:
            spec = fh.read()
        with open(os.path.join(folder, "out", "M.cfg"), encoding="utf-8") as fh:
            run.write("out/M.cfg", fh.read().replace("CHECK_DEADLOCK TRUE", "CHECK_DEADLOCK FALSE"))
        # A spec of a correct plugin takes seconds. A broken one can have no end of states.
        out = run.java(["-Xmx1g", "-XX:+UseParallelGC", "-cp", tlc_jar, "tlc2.TLC", "-workers", "1", "-metadir",
                        os.path.join(folder, "md"), "-dump", "dot", os.path.join(folder, "g.dot"), "M.tla"],
                       os.path.join(folder, "out"), TLC_SECONDS)
        run.write("tlc.txt", out)
        if "No error has been found" not in out:
            if failed:
                return None, {"models": 1}
            why = " ".join(re.findall(r"(?:Error|\*\*\*): ?(.*(?:\n(?!Error).*){0,3})", out))
            return ("STOPPED", why[:400].replace("\n", " ") or out[-400:]), {}
        if failed:
            return ("SILENT", "USE fails a step and TLC does not stop"), {}
        reached, stuck = graph(run, m, spec)
    except Skip as skip:
        if str(skip).startswith("unreadable"):
            return ("UNREADABLE", str(skip)), {}
        return None, {"skipped": 1}
    except (IndexError, KeyError) as e:
        return ("UNREADABLE", f"the graph of TLC: {e!r}"), {}
    counts = {"models": 1, "states": len(reached), "ends": len(stuck)}
    # A call: USE shows the state after each run only, and TLC also shows the states between its steps.
    if not states <= reached if m["call"] else states != reached:
        return ("STATE", f"only USE {sorted(states - reached)[:3]}, only TLC {sorted(reached - states)[:3]}"), counts
    if ends != stuck:
        return ("ENDS", f"only USE {sorted(ends - stuck)[:3]}, only TLC {sorted(stuck - ends)[:3]}"), counts
    return None, counts


def smaller(m):
    """The models that leave out one part of m."""
    def copy():
        return dict(m, extra=list(m["extra"]), operations=[dict(op, steps=[(label, list(st)) for label, st in op["steps"]])
                                                           for op in m["operations"]])

    for i in range(len(m["operations"]) - 1):
        c = copy()
        del c["operations"][i]
        yield c
    for i in range(len(m["extra"])):
        c = copy()
        del c["extra"][i]
        yield c
    for i, op in enumerate(m["operations"]):
        if op["pre"]:
            c = copy()
            c["operations"][i]["pre"] = ""
            yield c
        for j, (_, st) in enumerate(op["steps"]):
            if len(op["steps"]) > 1:
                c = copy()
                del c["operations"][i]["steps"][j]
                yield c
            for k, statement in enumerate(st):
                if statement != "self.w := self.w + 1":
                    c = copy()
                    del c["operations"][i]["steps"][j][1][k]
                    yield c


def shrink(home, tlc_jar, folder, m, kind):
    """Leaves out parts of the model while the same kind of finding stays."""
    best, changed = m, True
    while changed:
        changed = False
        for candidate in smaller(best):
            try:
                finding, _ = judge(home, tlc_jar, folder, candidate)
            except subprocess.TimeoutExpired:
                continue
            if finding and finding[0] == kind:
                best, changed = candidate, True
                break
    return best


def scratch_home(use_home, plugin_jar, work):
    home = os.path.join(work, "home")
    shutil.rmtree(home, ignore_errors=True)
    os.makedirs(os.path.join(home, "lib", "plugins"))
    for entry in os.listdir(use_home):
        if entry != "lib":
            os.symlink(os.path.join(use_home, entry), os.path.join(home, entry))
    for entry in os.listdir(os.path.join(use_home, "lib")):
        if entry != "plugins":
            os.symlink(os.path.join(use_home, "lib", entry), os.path.join(home, "lib", entry))
    os.symlink(plugin_jar, os.path.join(home, "lib", "plugins", "TlaPlugin.jar"))
    return home


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("use_home")
    ap.add_argument("plugin_jar")
    ap.add_argument("tlc_jar")
    ap.add_argument("--jobs", type=int, default=2)
    ap.add_argument("--keep")
    ap.add_argument("--seeds", help="FIRST-LAST, a batch other than the committed one")
    args = ap.parse_args()
    for path in (args.use_home, args.plugin_jar, args.tlc_jar):
        if not os.path.exists(path):
            print(f"missing input: {path}")
            return 2
    batches = [tuple(map(int, args.seeds.split("-")))] if args.seeds else [BATCH, ASSIGNED]
    seeds = [seed for first, last in batches for seed in range(first, last + 1)]
    work = os.path.abspath(args.keep) if args.keep else tempfile.mkdtemp(prefix="names-")
    os.makedirs(work, exist_ok=True)
    home = scratch_home(os.path.abspath(args.use_home), os.path.abspath(args.plugin_jar), work)
    tlc_jar = os.path.abspath(args.tlc_jar)

    def one(seed):
        m = generate(seed)
        folder = os.path.join(work, str(seed))
        try:
            finding, counts = judge(home, tlc_jar, folder, m)
        except subprocess.TimeoutExpired as e:
            finding, counts = ("TIMEOUT", str(e)), {}
        if not args.keep:
            shutil.rmtree(folder, ignore_errors=True)
        return seed, m, finding, counts

    try:
        with ThreadPoolExecutor(max_workers=args.jobs) as pool:
            results = list(pool.map(one, seeds))
        total = {k: sum(c.get(k, 0) for *_, c in results) for k in ("models", "states", "ends", "skipped", "refused")}
        failing = [(seed, m, finding) for seed, m, finding, _ in results if finding]
        for seed, _, (kind, detail) in failing[:20]:
            print(f"seed {seed} {kind}: {detail[:300]}")
        assigned = sum(c.get("models", 0) for seed, *_, c in results if seed >= ASSIGNED[0])
        print(f"{len(seeds)} seeds: {total['models']} models compared with {total['states']} states and "
              f"{total['ends']} ends, {assigned} of them calls that assign their parameters, {total['refused']} refused "
              f"for a call that ends a procedure, {total['skipped']} that USE cannot run to the bound")
        if failing:
            seed, m, (kind, detail) = min(failing, key=lambda x: (len(render(x[1])), x[0]))
            # Each try on a model whose spec has no end of states would take the whole timeout.
            small = m if kind == "TIMEOUT" else shrink(home, tlc_jar, os.path.join(work, "smallest"), m, kind)
            print(f"smallest failing model, seed {seed}, {kind}: {detail[:600]}")
            print(render(small))
        floor_ok = bool(args.seeds) or (total["models"] >= FLOOR_MODELS and total["states"] >= FLOOR_STATES
                                        and total["ends"] >= FLOOR_ENDS and assigned >= FLOOR_ASSIGNED)
        if not floor_ok:
            print(f"FAIL below the floor of {FLOOR_MODELS} models, {FLOOR_STATES} states, {FLOOR_ENDS} ends and "
                  f"{FLOOR_ASSIGNED} calls that assign their parameters")
        if failing or not floor_ok:
            print(f"FAIL {len(failing)} findings")
            return 1
        print(f"PASS {total['models']} models equal")
        return 0
    finally:
        shutil.rmtree(home, ignore_errors=True)
        if not args.keep:
            shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
