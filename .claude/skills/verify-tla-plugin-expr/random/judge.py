#!/usr/bin/env python3
"""Random judge of the TLA+ plugin's invariants over states, against USE's `check`.

usage: judge.py <USE home> <tla2tools.jar> <work dir> <first seed> <count> [--profile full|base] [--plant CLASS]
       judge.py <USE home> <tla2tools.jar> <work dir> --reduce <seed> [--class CLASS] [--profile full|base] [--plant CLASS]

Each seed makes one model: invariants over an init state and the states after one or two settings steps. USE's `check`
judges every invariant in every state. The plugin generates the spec once (`tla <dir>` in the same USE JVM), and one
TLC run evaluates every invariant of the spec in every state through a probe module. See README.md.
"""
import argparse
import json
import os
import random
import re
import shutil
import subprocess
import sys
import time
from concurrent.futures import ThreadPoolExecutor

CLASSES = ["SILENT", "ALARM", "LOUD", "STATES"]
ALL_FEATURES = ["enum", "nav", "isdefined", "including", "subsets", "delete"]
USE_CHUNK = 40          # models per USE JVM
MAX_STOPS = 14          # TLC restarts per model, one for each probe that stops TLC
TLC_JOBS = 2
COUNTS = ["verdicts", "agree", "rejected", "stop_ok", "unevaluated", "subsets_only"]


# ---------------------------------------------------------------- expressions

class N:
    """A node of an OCL expression. fmt holds {0}, {1} for the kids. `var` marks a variable, `binds` a variable that
    the last kid may use."""

    def __init__(self, type_, fmt, kids=(), var=None, binds=None):
        self.type, self.fmt, self.kids, self.var, self.binds = type_, fmt, list(kids), var, binds

    def text(self):
        return self.fmt.format(*[k.text() for k in self.kids])

    def closed(self, scope):
        if self.var is not None:
            return self.var in scope
        return all(k.closed(scope | {self.binds} if self.binds and i == len(self.kids) - 1 else scope)
                   for i, k in enumerate(self.kids))

    def size(self):
        return 1 + sum(k.size() for k in self.kids)


def leaf(type_, text):
    return N(type_, text.replace("{", "{{").replace("}", "}}"))


def var(type_, name):
    return N(type_, name, var=name)


LET_TYPES = {"I": "Integer", "B": "Boolean", "S": "String", "E": "Col", "F": "Sig", "C": "C", "D": "D",
             "SC": "Set(C)", "SD": "Set(D)"}
ATTRS = {"C": {"I": "x", "B": "b", "S": "t", "E": "e", "F": "f", "C": "o", "D": "k"},
         "D": {"I": "y", "E": "e", "C": "o"}}


class Grammar:
    def __init__(self, rnd, features, navs):
        self.rnd, self.on = rnd, features
        self.navs = navs  # class -> [(role, target class, multiplicity)]
        self.n = 0

    def pick(self, xs):
        return self.rnd.choice(xs)

    def fresh(self, prefix):
        self.n += 1
        return f"{prefix}{self.n}"

    def types(self):
        return ["I", "B", "S", "C", "D", "SC", "SD"] + (["E", "F"] if "enum" in self.on else [])

    def obj(self, cls, d, s):
        """An object expression that is not the literal null: a variable, an attribute or a single-valued navigation."""
        opts = [lambda: var(cls, self.pick([v for v, t in s if t == cls]))] * 5 if any(t == cls for _, t in s) else []
        if d > 0:
            opts += [lambda: self.attr(cls, d, s)] * 2
            for src in ("C", "D"):
                for role, target, mult in self.navs.get(src, []):
                    if target == cls and mult != "*":
                        opts += [lambda src=src, role=role: N(cls, "{0}." + role, [self.obj(src, d - 1, s)])] * 2
        if opts:
            return self.pick(opts)()
        # No variable of the class in scope and no depth left.
        other = "D" if cls == "C" else "C"
        owner = var(other, self.pick([v for v, t in s if t == other]))
        return N(cls, "{0}." + ATTRS[other][cls], [owner])

    def attr(self, t, d, s):
        owners = [c for c in ("C", "D") if t in ATTRS[c]]
        have = [c for c in owners if any(x == c for _, x in s)]
        owner = self.pick(have if have and (d <= 1 or self.rnd.random() < .7) else owners)
        return N(t, "{0}." + ATTRS[owner][t], [self.obj(owner, d - 1, s)])

    def common(self, t, d, s):
        if self.rnd.random() < .5:
            return N(t, "(if {0} then {1} else {2} endif)",
                     [self.gen("B", d - 1, s), self.gen(t, d - 1, s), self.gen(t, d - 1, s)])
        vt = self.pick(self.types())
        v = self.fresh("l")
        return N(t, "(let %s : %s = {0} in {1})" % (v, LET_TYPES[vt]),
                 [self.gen(vt, d - 1, s), self.gen(t, d - 1, s + [(v, vt)])], binds=v)

    def gen(self, t, d, s):
        r = self.rnd.random()
        lets = [v for v, x in s if x == t and v.startswith("l")]
        if lets and r < .25:
            return var(t, self.pick(lets))
        if d > 1 and r > .9 and t != "B":
            return self.common(t, d, s)
        return getattr(self, "g_" + t)(d, s)

    def g_I(self, d, s):
        k = self.rnd.random()
        if d <= 0 or k < .2:
            n = self.rnd.randint(-1, 3)
            return leaf("I", str(n) if n >= 0 else f"({n})")
        if k < .65:
            return self.attr("I", d, s)
        if k < .9:
            single = self.single_nav_set(d, s)
            if single is not None and self.rnd.random() < .25:
                return N("I", "{0}->size()", [single[0]])
            return N("I", "{0}->size()", [self.gen(self.pick(["SC", "SD"]), d - 1, s)])
        return N("I", "({0} + {1})", [self.gen("I", d - 1, s), self.gen("I", d - 1, s)])

    def scalar(self, t, literals, d, s):
        if d <= 0 or self.rnd.random() < .4:
            return leaf(t, self.pick(literals))
        return self.attr(t, d, s)

    def g_S(self, d, s):
        return self.scalar("S", ["'a'", "'red'", "''", "'Col::red'", "'off'"], d, s)

    def g_E(self, d, s):
        return self.scalar("E", ["Col::red", "Col::green"], d, s)

    def g_F(self, d, s):
        return self.scalar("F", ["Sig::red", "Sig::off"], d, s)

    def g_C(self, d, s):
        return self.obj_value("C", d, s)

    def g_D(self, d, s):
        return self.obj_value("D", d, s)

    def obj_value(self, cls, d, s):
        if self.rnd.random() < .08 or (d <= 0 and not any(t == cls for _, t in s)):
            return leaf(cls, "null")
        return self.obj(cls, d, s)

    def single_nav_set(self, d, s):
        """A navigation to a 0..1 end, which OCL lets an arrow operation treat as a set: (node, target class)."""
        opts = [(src, role, target) for src in ("C", "D") for role, target, mult in self.navs.get(src, []) if mult == "0..1"]
        if d <= 0 or not opts:
            return None
        src, role, target = self.pick(opts)
        return N("N" + target, "{0}." + role, [self.obj(src, d - 1, s)]), target

    def g_SC(self, d, s):
        return self.coll("C", d, s)

    def g_SD(self, d, s):
        return self.coll("D", d, s)

    def coll(self, cls, d, s):
        t = "S" + cls
        navs = [(src, role) for src in ("C", "D") for role, target, mult in self.navs.get(src, [])
                if target == cls and mult == "*"]
        k = self.rnd.random()
        if d > 0 and navs and k < .5:
            src, role = self.pick(navs)
            return N(t, "{0}." + role, [self.obj(src, d - 1, s)])
        if d <= 0 or k < .65:
            return leaf(t, cls + ".allInstances()")
        if k < .75:
            v = self.fresh("v")
            return N(t, "{0}->select(%s | {1})" % v, [self.coll(cls, d - 1, s), self.gen("B", d - 1, s + [(v, cls)])], binds=v)
        if "including" in self.on and k < .88:
            return N(t, "{0}->including({1})", [self.gen(t, d - 1, s), self.gen(cls, d - 1, s)])
        second = self.gen(cls, d - 1, s)
        return N(t, "Set{{{0}, {1}}}", [self.obj(cls, d - 1, s), second])

    def literal_set(self, d, s):
        """A set of values, of one kind or of mixed kinds, with the kind of an element to look up."""
        kinds = ["I", "S"] + (["E", "F"] if "enum" in self.on else [])
        a = self.pick(kinds)
        b = self.pick(kinds) if self.rnd.random() < .15 else a
        return N("SM", "Set{{{0}, {1}}}", [self.gen(a, d - 1, s), self.gen(b, d - 1, s)]), self.pick([a, b])

    def g_B(self, d, s):
        rnd = self.rnd
        if d <= 0:
            vs = [v for v, t in s if t == "B"]
            if vs and rnd.random() < .5:
                return var("B", self.pick(vs))
            return leaf("B", self.pick(["true", "false"]))
        k = rnd.randrange(100)
        if k < 28:
            return self.equality(d, s)
        if k < 36 and "isdefined" in self.on:
            return self.definedness("isDefined", d, s)
        if k < 44:
            return self.definedness("isUndefined", d, s)
        if k < 54:
            op = self.pick(["includes", "excludes"])
            r = rnd.random()
            if r < .3:
                node, kind = self.literal_set(d, s)
                arg = leaf(kind, "null") if rnd.random() < .15 else self.gen(kind, d - 1, s)
                return N("B", "{0}->%s({1})" % op, [node, arg])
            single = self.single_nav_set(d, s)
            if single is not None and r > .9:
                return N("B", "{0}->%s({1})" % op, [single[0], self.gen(single[1], d - 1, s)])
            cls = self.pick(["C", "D"])
            return N("B", "{0}->%s({1})" % op, [self.gen("S" + cls, d - 1, s), self.gen(cls, d - 1, s)])
        if k < 57:
            cls = self.pick(["C", "D"])
            return N("B", "{0}->includesAll({1})", [self.gen("S" + cls, d - 1, s), self.gen("S" + cls, d - 1, s)])
        if k < 61:
            op = self.pick(["isEmpty", "notEmpty"])
            single = self.single_nav_set(d, s)
            if single is not None and rnd.random() < .3:
                return N("B", "{0}->%s()" % op, [single[0]])
            return N("B", "{0}->%s()" % op, [self.gen(self.pick(["SC", "SD"]), d - 1, s)])
        if k < 72:
            cls = self.pick(["C", "D"])
            v = self.fresh("v")
            return N("B", "{0}->%s(%s | {1})" % (self.pick(["forAll", "exists"]), v),
                     [self.gen("S" + cls, d - 1, s), self.gen("B", d - 1, s + [(v, cls)])], binds=v)
        if k < 84:
            op = self.pick(["and", "or", "implies"])
            return N("B", "({0} %s {1})" % op, [self.gen("B", d - 1, s), self.gen("B", d - 1, s)])
        if k < 89:
            return N("B", "(not {0})", [self.gen("B", d - 1, s)])
        if k < 92:
            return N("B", "({0} %s {1})" % self.pick(["<", "<=", ">"]), [self.gen("I", d - 1, s), self.gen("I", d - 1, s)])
        if k < 95:
            return self.attr("B", d, s)
        return self.common("B", d, s)

    def definedness(self, op, d, s):
        t = self.pick(self.types())
        arrow = "->" if t in ("SC", "SD") else "."
        return N("B", "{0}%s%s()" % (arrow, op), [self.gen(t, d - 1, s)])

    def equality(self, d, s):
        rnd = self.rnd
        op = self.pick(["=", "<>"])
        t = self.pick(self.types() + (["E", "F", "E"] if "enum" in self.on else []))
        u = t
        r = rnd.random()
        if r < .12:
            a, b = self.gen(t, d - 1, s), leaf(t, "null")
            if rnd.random() < .5:
                a, b = b, a
            return N("B", "({0} %s {1})" % op, [a, b])
        if r < .35:
            # Unrelated kinds: an enumeration with a literal of the other one, a string or an integer, and a string
            # with an integer.
            if t in ("E", "F"):
                u = self.pick(["E", "F", "S", "I"])
            elif t in ("S", "I"):
                u = self.pick(["S", "I"])
        return N("B", "({0} %s {1})" % op, [self.gen(t, d - 1, s), self.gen(u, d - 1, s)])


# ---------------------------------------------------------------- models

def multiplicity(rnd):
    return rnd.choice(["0..1", "1", "*", "*", "0..1"])


class Model:
    """The random parts of the model of a seed. Reduction removes from the lists and rewrites invariant trees."""

    def __init__(self, seed, features):
        rnd = random.Random(seed)
        self.seed, self.features = seed, features
        # A broken seed may put two links at a single end, which stops TLC on a navigation, so it has fewer invariants.
        self.broken = rnd.random() < .25
        self.assocs = {"A": (multiplicity(rnd), multiplicity(rnd)), "S": (multiplicity(rnd), multiplicity(rnd))}
        if "subsets" in features and rnd.random() < .75:
            cc, ds = self.assocs["A"]
            self.assocs["Sub"] = (multiplicity(rnd) if cc == "*" else rnd.choice(["0..1", "0..1", "1"]),
                                  multiplicity(rnd) if ds == "*" else rnd.choice(["0..1", "0..1", "1"]))
        self.both_subsets = "Sub" in self.assocs and rnd.random() < .3
        self.objects = {"C": ["c1", "c2"] + (["c3"] if rnd.random() < .15 else []),
                        "D": ["d1"] + (["d2"] if rnd.random() < .6 else [])}
        self.setup, links = [], {}
        for cls, names in self.objects.items():
            for o in names:
                for t, attr in ATTRS[cls].items():
                    if (t in ("E", "F") and "enum" not in features) or rnd.random() > .7:
                        continue
                    self.setup.append(f"self.{o}.{attr} := {self.value(rnd, t)}")
        for name in self.assocs:
            links[name] = []
            for a, b in self.pairs(name):
                if name == "Sub" and (a, b) not in links["A"] and rnd.random() > .08:
                    continue
                if rnd.random() < (.6 if name == "Sub" else .45) and self.fits(name, links[name], a, b):
                    links[name].append((a, b))
                    self.setup.append(f"insert (self.{a}, self.{b}) into {name}")
        # Most seeds relax a [1] end that the links leave empty, so that a state can break `subsets` alone.
        if not self.broken and rnd.random() < .8:
            for name in self.assocs:
                ends = list(self.assocs[name])
                for side in (0, 1):
                    opposite = self.objects["C" if name == "S" or side == 1 else "D"]
                    if ends[side] == "1" and any(all(pair[1 - side] != o for pair in links[name]) for o in opposite):
                        ends[side] = "0..1"
                self.assocs[name] = tuple(ends)
        self.navs = self.roles()
        self.steps = []
        for _ in range(rnd.choice([1, 2, 2])):
            body = []
            for _ in range(rnd.choice([1, 2, 3])):
                body += self.effect(rnd, links)
            self.steps.append(body or ["self.c1.x := 0"])
        g = Grammar(rnd, features, self.navs)
        self.invs = []
        for k in range(40 if self.broken else 150):
            cls = rnd.choice(["C", "C", "D"])
            count = rnd.choice([0, 0, 0, 1, 2, 2, 3])
            names = (["a", "b", "c"] if cls == "C" else ["p", "q", "r"])[:count]
            scope = [(v, cls) for v in (names or ["self"])]
            self.invs.append((k, cls, names, g.gen("B", rnd.choice([1, 2, 3, 3, 4]), scope)))

    def roles(self):
        navs = {"C": [], "D": []}
        if "nav" not in self.features:
            return navs
        cc, ds = self.assocs["A"]
        prev, nxt = self.assocs["S"]
        navs["C"] += [("ds", "D", ds), ("next", "C", nxt), ("prev", "C", prev)]
        navs["D"] += [("cc", "C", cc)]
        if "Sub" in self.assocs:
            pickers, pick = self.assocs["Sub"]
            navs["C"] += [("pick", "D", pick)]
            navs["D"] += [("pickers", "C", pickers)]
        return navs

    def pairs(self, name):
        return [(a, b) for a in self.objects["C"] for b in self.objects["C" if name == "S" else "D"]]

    def fits(self, name, links, a, b):
        if self.broken:
            return True
        left, right = self.assocs[name]
        return not (left != "*" and any(y == b for _, y in links)) and not (right != "*" and any(x == a for x, _ in links))

    def value(self, rnd, t):
        if rnd.random() < .1:
            return "null"
        if t == "I":
            return str(rnd.randint(-1, 3))
        if t == "B":
            return rnd.choice(["true", "false"])
        if t == "S":
            return rnd.choice(["'a'", "'red'", "''", "'Col::red'", "'off'"])
        if t == "E":
            return rnd.choice(["Col::red", "Col::green"])
        if t == "F":
            return rnd.choice(["Sig::red", "Sig::off"])
        return "self." + rnd.choice(self.objects[t])

    def effect(self, rnd, links):
        r = rnd.random()
        if r < .55:
            cls = rnd.choice(["C", "C", "D"])
            o = rnd.choice(self.objects[cls])
            t = rnd.choice([t for t in ATTRS[cls] if t not in ("E", "F") or "enum" in self.features])
            return [f"self.{o}.{ATTRS[cls][t]} := {self.value(rnd, t)}"]
        name = rnd.choice(list(links))
        if r < .8 or "delete" not in self.features:
            free = [(a, b) for a, b in self.pairs(name) if (a, b) not in links[name] and self.fits(name, links[name], a, b)]
            if not free:
                return []
            a, b = rnd.choice(free)
            links[name].append((a, b))
            return [f"insert (self.{a}, self.{b}) into {name}"]
        if not links[name]:
            return []
        a, b = rnd.choice(links[name])
        links[name].remove((a, b))
        return [f"delete (self.{a}, self.{b}) from {name}"]

    def invariant_text(self, inv):
        k, cls, names, body = inv
        head = f"context {', '.join(names)} : {cls}" if names else f"context {cls}"
        return f"{head} inv I{k}: {body.text()}"

    def render(self):
        enum = "enum" in self.features
        refs = [(o, cls) for cls, names in self.objects.items() for o in names]
        attrs = {"C": [("x", "Integer"), ("b", "Boolean"), ("t", "String"), ("e", "Col"), ("f", "Sig"), ("o", "C"),
                       ("k", "D")], "D": [("y", "Integer"), ("e", "Col"), ("o", "C")]}
        out = ['@tla(init="R::setup", invariants="every-state")', f"model M{self.seed}", ""]
        if enum:
            out += ["enum Col { red, green }", "enum Sig { red, off }", ""]
        for cls, pool in (("C", 3), ("D", 2)):
            out += [f'@tla(objects="{pool}")', f"class {cls}", "attributes"]
            out += [f"  {a} : {t}" for a, t in attrs[cls] if enum or t not in ("Col", "Sig")]
            out += ["end", ""]
        out += ['@tla(objects="1")', "class R", "attributes"]
        out += [f"  {o} : {cls}" for o, cls in refs] + ["  n : Integer init: 0", "operations", "  setup()", "  begin",
                                                       "    declare c : C, d : D;"]
        body = []
        for o, cls in refs:
            body += [f"{cls.lower()} := new {cls}", f"self.{o} := {cls.lower()}"]
        out += [";\n".join("    " + x for x in body + self.setup), "  end"]
        for i, step in enumerate(self.steps):
            out += ["", '  @tla(step="call")', f"  s{i + 1}()", "  begin"]
            out += [";\n".join("    " + x for x in [f"self.n := {i + 1}"] + step), "  end", f"    pre p{i + 1}: self.n = {i}"]
        out += ["end", ""]
        ends = {"A": ("cc", "D", "ds"), "S": ("prev", "C", "next")}
        for name, (left, cls, right) in ends.items():
            if name in self.assocs:
                out += [f"association {name} between", f"  C[{self.assocs[name][0]}] role {left}",
                        f"  {cls}[{self.assocs[name][1]}] role {right}", "end", ""]
        if "Sub" in self.assocs:
            pickers, pick = self.assocs["Sub"]
            out += ["association Sub between",
                    f"  C[{pickers}] role pickers" + (" subsets cc" if self.both_subsets else ""),
                    f"  D[{pick}] role pick subsets ds", "end", ""]
        out += ["constraints"] + [self.invariant_text(i) for i in self.invs]
        return "\n".join(out) + "\n"


# ---------------------------------------------------------------- USE

def write(path, text):
    with open(path, "w", encoding="utf-8") as fh:
        fh.write(text)


def read(path):
    with open(path, encoding="utf-8") as fh:
        return fh.read()


def java(args, cwd, timeout):
    r = subprocess.run(["java", "-XX:TieredStopAtLevel=1", "-XX:+UseSerialGC", "-Xmx1g"] + args, cwd=cwd, text=True,
                       stdout=subprocess.PIPE, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, timeout=timeout)
    return re.sub(r"Picked up.*\n", "", r.stdout)


def run_use(home, work, cases, extra_command=None):
    """cases: (name, folder, model text, number of steps). One JVM for USE_CHUNK models.
    Returns {name: transcript of that model}."""
    out = {}
    for at in range(0, len(cases), USE_CHUNK):
        chunk = cases[at:at + USE_CHUNK]
        script = []
        for name, folder, text, steps in chunk:
            shutil.rmtree(folder, ignore_errors=True)
            os.makedirs(folder)
            write(f"{folder}/m.use", text)
            # `c` unwinds a refused call, which would else block every later command; with no refused call it does nothing.
            script += [f"?'@@BEGIN {name}'", f"open {folder}/m.use", "!new R('r')", "!r.setup()", "c", "?r.n", "check"]
            for i in range(steps):
                script += [f"!r.s{i + 1}()", "c", "?r.n", "check"]
            script += [extra_command.format(folder) if extra_command else f"tla {folder}/out", f"?'@@END {name}'"]
        write(f"{work}/use.cmd", "\n".join(script) + "\n")
        log = java(["-Xss256m", f"-Djava.io.tmpdir={work}", "-jar", f"{home}/lib/use-gui.jar", f"-H={home}", "-nogui", "-nr",
                    f"{chunk[0][1]}/m.use", f"{work}/use.cmd"], work, 600)
        write(f"{work}/use.log", log)
        for name, folder, _, _ in chunk:
            m = re.search(rf"-> '@@BEGIN {name}' : String\n(.*?)-> '@@END {name}' : String", log, re.S)
            out[name] = m.group(1) if m else ""
            write(f"{folder}/use.txt", out[name])
    return out


def use_states(text):
    """One (n, {k: verdict}, kinds of structure violation) for each distinct state that USE reached."""
    states = []
    parts = re.split(r"-> (\d+) : Integer\n", text)
    for n, part in zip(parts[1::2], parts[2::2]):
        if "checking invariants" not in part or (states and states[-1][0] == int(n)):
            continue
        verdicts = {}
        for entry in re.split(r"checking invariant \(", part)[1:]:
            name = re.match(r"\d+\) `\w+::I(\d+)':", entry)
            verdict = re.search(r"(?:': |^)(OK|FAILED|N/A)\.?$", entry, re.M)
            if name and verdict:
                verdicts[int(name.group(1))] = verdict.group(1)
        total = re.search(r"checked \d+ invariants? in [^\n]*", part)
        broken = {kind for kind, mark in [("multiplicity", "Multiplicity constraint violation"),
                                          ("subsets", "Constraint 'subsets")] if mark in part}
        if total is None or ("structure violation" in total.group(0) and not broken):
            broken.add("other")
        states.append((int(n), verdicts, broken))
    return states


# ---------------------------------------------------------------- TLC

def reason(output):
    errors = re.findall(r"Error: (.*(?:\n(?!Error|\d+ states).*){0,6})", output)
    return re.sub(r"\s+", " ", " ".join(errors))[:400]


def tlc_probe(jar, work, folder, module, names):
    """Evaluates each invariant of `names` in each state of the generated spec. Returns ({(level, name): value},
    {(level, name): error}, distinct states, error outside a probe)."""
    out_dir = f"{folder}/out"
    cfg = read(f"{out_dir}/{module}.cfg")
    head = "\n".join(x for x in cfg.splitlines() if not re.match(r"(INVARIANT|PROPERTY|CHECK_DEADLOCK)", x))
    values, stops, skip = {}, {}, {}
    while True:
        probe = f"---- MODULE Probe ----\nEXTENDS {module}\n"
        for i, name in enumerate(names):
            done = "{" + ", ".join(str(x) for x in sorted(skip.get(name, ()))) + "}"
            probe += (f'P{i} == IF TLCGet("level") \\in {done} THEN TRUE ELSE PrintT(<<"GO", TLCGet("level"), {i}>>) /\\ '
                      f'PrintT(<<"V", TLCGet("level"), {i}, {name}>>)\n')
        write(f"{out_dir}/Probe.tla", probe + "====\n")
        write(f"{out_dir}/Probe.cfg", head + "\nCHECK_DEADLOCK FALSE\n"
              + "".join(f"INVARIANT P{i}\n" for i in range(len(names))))
        out = java(["-Xss64m", "-Xshare:auto", "-XX:+AutoCreateSharedArchive", f"-XX:SharedArchiveFile={work}/tlc.jsa",
                    "-Xlog:cds*=off", f"-Djava.io.tmpdir={folder}", "-cp", jar, "tlc2.TLC", "-workers", "1",
                    "-metadir", f"{folder}/md", "-config", "Probe.cfg", "Probe.tla"], out_dir, 300)
        out = re.sub(r"\n[ \t]+", " ", out)
        write(f"{folder}/tlc.txt", out)
        shutil.rmtree(f"{folder}/md", ignore_errors=True)
        for level, i, v in re.findall(r'<<"V", (\d+), (\d+), (.*?)>>[ \t]*\n', out):
            values[int(level), names[int(i)]] = v
        distinct = re.findall(r"([\d,]+) distinct states found", out)
        distinct = int(distinct[-1].replace(",", "")) if distinct else None
        if "No error has been found" in out:
            return values, stops, distinct, None
        go = re.findall(r'<<"GO", (\d+), (\d+)>>', out)
        if go:
            level, name = int(go[-1][0]), names[int(go[-1][1])]
            if (level, name) not in values and level not in skip.get(name, ()):
                stops[level, name] = reason(out)
                skip.setdefault(name, set()).add(level)
                if len(stops) < MAX_STOPS:
                    continue
                return values, stops, None, None
        return values, stops, distinct, reason(out) or out[-400:]


# ---------------------------------------------------------------- judging

def plant_fault(folder, module, kind, states, model):
    """Hand edits that make a class happen, to show that the judge reports it."""
    path = f"{folder}/out/{module}.tla"
    spec = read(path)
    if kind == "SILENT":
        # The second context variable is bound to the first one, as in a lowering that confuses them.
        write(path, re.sub(r"^(I\d+ == )\\A (0c__\w+), (0c__\w+)((?:, 0c__\w+)?) \\in (\w+) : ",
                           lambda m: f"{m[1]}\\A {m[2]} \\in {m[5]} : \\A {m[3]} \\in {{{m[2]}}} : "
                           + (f"\\A {m[4][2:]} \\in {m[5]} : " if m[4] else ""), spec, flags=re.M))
    elif kind in ("ALARM", "LOUD"):
        for k, _, _, _ in model.invs:
            if states[0][1].get(k) == "OK" and re.search(rf"^I{k} == ", spec, re.M):
                body = "FALSE" if kind == "ALARM" else "\\A x \\in C : x + 1 > 0"
                write(path, re.sub(rf"^I{k} == .*$", lambda _: f"I{k} == {body}", spec, count=1, flags=re.M))
                return


def judge(jar, work, folder, model, use_text, plant=None):
    """Returns (findings [(class, invariant or None, detail)], counts, refusal codes)."""
    counts = dict.fromkeys(COUNTS, 0)
    codes = []
    module = f"M{model.seed}"
    if f"Model {module} (" not in use_text:
        errors = [x for x in use_text.splitlines() if re.match(r"(m\.use:\d|Error)", x)] or [use_text[:300]]
        return [("BADMODEL", None, "USE does not load the model: " + " ".join(errors)[:300])], counts, codes
    states = use_states(use_text)
    if not states or any(len(v) != len(model.invs) for _, v, _ in states):
        return [("BADMODEL", None, "cannot read every verdict of USE: " + use_text[-300:].replace("\n", " "))], counts, codes
    try:
        verdict = json.loads(read(f"{folder}/out/tla-verdict.json"))
    except (OSError, ValueError):
        return [("LOUD", None, "no tla-verdict.json: " + use_text[-300:].replace("\n", " "))], counts, codes
    removed = {e["element"]: e.get("code") or ("DEPENDS_ON_REMOVED" if "depends" in e else e.get("reason", "?"))
               for e in verdict.get("slice", [])
               if e["status"] != "translated" and e["kind"] != "type"}
    codes += list(removed.values())
    if not os.path.exists(f"{folder}/out/{module}.tla"):
        return [], counts, codes or [r["code"] for r in verdict.get("refusals", [])[:1]] or ["NO_SPEC"]
    spec = read(f"{folder}/out/{module}.tla")
    checked = set(re.findall(r"^INVARIANT (\S+)", read(f"{folder}/out/{module}.cfg"), re.M))
    findings = []
    mine = {f"I{k}": (k, cls) for k, cls, _, _ in model.invs}
    have = []
    for inv, (k, cls) in mine.items():
        if f"{cls}::{inv}" in removed:
            continue
        if inv not in checked or not re.search(rf"^{inv} ==", spec, re.M):
            findings.append(("SILENT", k, "the cfg does not check it and the slice does not list it as removed"))
            continue
        have.append(inv)
    extras = sorted(checked - set(mine))
    steps_removed = any(re.match(r"R::s\d", e) for e in removed)
    if plant:
        plant_fault(folder, module, plant, states, model)
    values, stops, distinct, outside = tlc_probe(jar, work, folder, module, have + extras)
    if outside:
        findings.append(("LOUD", None, "TLC stopped outside the probes: " + outside))
    # An association that the slice removes has no multiplicity invariant, so the structure is not compared then.
    compare_structure = not any(a in removed for a in model.assocs)
    for index, (_, verdicts, broken) in enumerate(states):
        level = index + 1
        if steps_removed and level > 1:
            break
        for inv in have:
            k = mine[inv][0]
            use = verdicts[k]
            if (level, inv) in stops:
                why = stops[level, inv]
                counts["verdicts"] += 1
                counts["rejected"] += use != "OK"
                # A named refusal of the spec where USE rejects too is an error in both.
                if "Assert" in why and use != "OK":
                    counts["agree"] += 1
                    counts["stop_ok"] += 1
                else:
                    findings.append(("LOUD", k, f"state {index}, USE says {use}: {why}"))
                continue
            if (level, inv) not in values:
                counts["unevaluated"] += 1
                continue
            counts["verdicts"] += 1
            counts["rejected"] += use != "OK"
            true = values[level, inv] == "TRUE"
            if true == (use == "OK"):
                counts["agree"] += 1
            else:
                findings.append(("SILENT" if true else "ALARM", k, f"state {index}, USE says {use}, the spec says "
                                 f"{values[level, inv]}"))
        stopped = [stops[level, x] for x in extras if (level, x) in stops]
        if stopped:
            findings.append(("LOUD", None, f"state {index}, a structure invariant stops TLC: {stopped[0]}"))
        elif compare_structure and all((level, x) in values for x in extras):
            false = [x for x in extras if values[level, x] != "TRUE"]
            counts["verdicts"] += 1
            counts["rejected"] += bool(broken)
            counts["subsets_only"] += broken == {"subsets"}
            if (not broken) == (not false):
                counts["agree"] += 1
            elif false:
                findings.append(("ALARM", None, f"state {index}: USE accepts the structure, the spec violates {false}"))
            else:
                findings.append(("SILENT", None, f"state {index}: USE rejects the structure ({', '.join(sorted(broken))}), "
                                 f"the spec holds {extras}"))
    # The plant of STATES edits the expected value.
    expected = len(states) + (plant == "STATES")
    if distinct is not None and not steps_removed and distinct != expected:
        findings.append(("STATES", None, f"expected {expected} distinct states, TLC finds {distinct}"))
    if not steps_removed and not outside and have + extras and len(stops) < MAX_STOPS:
        seen = {level for level, _ in list(values) + list(stops)}
        for index in range(len(states)):
            if index + 1 not in seen:
                findings.append(("SILENT", None, f"TLC never reaches the state {index} of USE"))
    return findings, counts, codes


def evaluate(home, jar, work, jobs, plant=None):
    """jobs: (name, Model). One USE pass for all, then one TLC run per model."""
    texts = run_use(home, work, [(name, f"{work}/{name}", m.render(), len(m.steps)) for name, m in jobs])

    def one(job):
        name, model = job
        try:
            return judge(jar, work, f"{work}/{name}", model, texts[name], plant)
        except subprocess.TimeoutExpired as error:
            return [("LOUD", None, f"timeout: {str(error)[-200:]}")], dict.fromkeys(COUNTS, 0), []

    # The first run alone writes the JVM's class archive (work/tlc.jsa), which the parallel runs only read.
    with ThreadPoolExecutor(TLC_JOBS) as pool:
        return [one(jobs[0])] + list(pool.map(one, jobs[1:]))


def plugin_check(home, jar, work, model):
    """The verdict of `tla -check` itself on a model."""
    text = run_use(home, work, [("confirm", f"{work}/confirm", model.render(), len(model.steps))],
                   extra_command=f"tla -check -tlc {jar} {{}}/out")["confirm"]
    return " | ".join(x for x in text.splitlines() if x.startswith(("tla:", "Error: tla:")))[-300:]


def clone(model, **changes):
    other = object.__new__(Model)
    other.__dict__.update(model.__dict__)
    other.__dict__.update(changes)
    return other


def describe(model, number):
    return next(model.invariant_text(i) for i in model.invs if i[0] == number) if number is not None else ""


# ---------------------------------------------------------------- reduction

def rewrites(node, scope):
    """Every tree that is smaller by one rewrite: a node replaced by a descendant of its type, or by an atom."""
    atoms = {"B": ["true", "false"], "I": ["1"], "S": ["'a'"], "E": ["Col::red"], "F": ["Sig::red"],
             "SC": ["C.allInstances()"], "SD": ["D.allInstances()"]}
    if node.size() > 1:
        stack = list(node.kids)
        while stack:
            d = stack.pop()
            stack += d.kids
            if d.type == node.type and d.fmt != "null" and d.closed(scope):
                yield d
        for a in atoms.get(node.type, []):
            yield leaf(node.type, a)
        if node.type in ("C", "D"):
            for v in sorted(scope):
                yield var(node.type, v)
    for i, kid in enumerate(node.kids):
        inner = scope | {node.binds} if node.binds and i == len(node.kids) - 1 else scope
        for r in rewrites(kid, inner):
            if r.size() < kid.size():
                kids = list(node.kids)
                kids[i] = r
                yield N(node.type, node.fmt, kids, node.var, node.binds)


def reduce_model(home, jar, work, model, wanted, plant=None):
    """Shrinks one differing model while the class stays. Stops after about 50 seconds."""
    start = time.time()

    def run(jobs):
        return evaluate(home, jar, work, jobs, plant)

    findings = run([("r0", model)])[0][0]
    findings = [f for f in findings if f[0] == wanted or (wanted is None and f[0] != "BADMODEL")]
    if not findings:
        print(f"seed {model.seed}: no difference to reduce")
        return 2
    wanted, number, detail = findings[0]

    def shows(result, number_):
        return any(c == wanted and k == number_ for c, k, _ in result[0])

    best = clone(model, invs=[i for i in model.invs if i[0] == number])
    if not shows(run([("r0", best)])[0], number):
        best = model
    changed = True
    while changed and time.time() - start < 50:
        changed = False
        # The big cuts come first: no step, no init statement, then one part less.
        candidates = [clone(best, steps=[], setup=[])] if best.steps or best.setup else []
        candidates += [clone(best, steps=best.steps[:-1])] if best.steps else []
        for i, step in enumerate(best.steps):
            candidates += [clone(best, steps=best.steps[:i] + [step[:j] + step[j + 1:]] + best.steps[i + 1:])
                           for j in range(len(step)) if len(step) > 1]
        half = max(1, len(best.setup) // 2)
        candidates += [clone(best, setup=best.setup[:j] + best.setup[j + half:]) for j in range(0, len(best.setup), half)]
        if half > 1:
            candidates += [clone(best, setup=best.setup[:j] + best.setup[j + 1:]) for j in range(len(best.setup))]
        for i in range(0, len(candidates), 8):
            part = candidates[i:i + 8]
            results = run([(f"r{j}", c) for j, c in enumerate(part)])
            hit = next((c for c, r in zip(part, results) if shows(r, number)), None)
            if hit:
                best, changed = hit, True
            if hit or time.time() - start > 50:
                break
        if number is None or len(best.invs) != 1 or time.time() - start > 50:
            continue
        # All smaller bodies are invariants of one model, so one run tries them all.
        k, cls, names, body = best.invs[0]
        trees = sorted({t.text(): t for t in rewrites(body, set(names or ["self"]))}.values(), key=N.size)[:60]
        if not trees:
            continue
        results = run([("r0", clone(best, invs=[(j, cls, names, t) for j, t in enumerate(trees)]))])[0]
        for j, t in enumerate(trees):
            if shows(results, j):
                one = clone(best, invs=[(k, cls, names, t)])
                if shows(run([("r0", one)])[0], k):
                    best, changed = one, True
                    break
    folder = f"{work}/reduced{model.seed}"
    os.makedirs(folder, exist_ok=True)
    write(f"{folder}/m.use", best.render())
    result = run([("r0", best)])[0]
    detail = next((d for c, k, d in result[0] if c == wanted and k == number), detail)
    print(f"seed {model.seed} {wanted} {folder}/m.use {detail}")
    if number is not None:
        print(f"  invariant: {describe(best, number)}")
    print(f"  tla -check{' (without the planted edit)' if plant else ''}: {plugin_check(home, jar, work, best)}")
    return 1


# ---------------------------------------------------------------- main

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("home")
    ap.add_argument("jar")
    ap.add_argument("work")
    ap.add_argument("first", type=int, nargs="?")
    ap.add_argument("count", type=int, nargs="?")
    ap.add_argument("--reduce", type=int)
    ap.add_argument("--class", dest="cls", type=str.upper, choices=CLASSES)
    ap.add_argument("--profile", choices=["full", "base"], default="full")
    ap.add_argument("--plant", type=str.upper, choices=CLASSES)
    a = ap.parse_args()
    features = set(ALL_FEATURES) if a.profile == "full" else set()
    home, jar, work = map(os.path.abspath, (a.home, a.jar, a.work))
    os.makedirs(work, exist_ok=True)
    if a.reduce is not None:
        return reduce_model(home, jar, work, Model(a.reduce, features), a.cls, a.plant)
    if a.first is None or a.count is None:
        ap.error("give <first seed> <count>, or --reduce <seed>")
    start = time.time()
    jobs = [(f"m{seed}", Model(seed, features)) for seed in range(a.first, a.first + a.count)]
    results = evaluate(home, jar, work, jobs, a.plant)
    total = dict.fromkeys(COUNTS, 0)
    refused, classes = {}, dict.fromkeys(CLASSES + ["BADMODEL"], 0)
    compared, confirmed = 0, set()
    for (name, model), (findings, counts, codes) in zip(jobs, results):
        for key in total:
            total[key] += counts[key]
        compared += counts["verdicts"] > 0
        for code in codes:
            refused[code] = refused.get(code, 0) + 1
        seen = set()
        for cls, number, detail in findings:
            if (cls, number) in seen:
                continue
            seen.add((cls, number))
            classes[cls] += 1
            print(f"seed {model.seed} {cls} {work}/{name}/m.use {detail} {describe(model, number)}".rstrip())
            if cls not in confirmed and cls != "BADMODEL" and not a.plant:
                confirmed.add(cls)
                one = clone(model, invs=[i for i in model.invs if i[0] == number]) if number is not None else model
                print(f"  tla -check on {'that invariant alone' if number is not None else 'that model'}: "
                      f"{plugin_check(home, jar, work, one)}")
        if not seen:
            shutil.rmtree(f"{work}/{name}", ignore_errors=True)
    seconds = time.time() - start
    print(f"seeds {a.first}-{a.first + a.count - 1}: models compared {compared}/{a.count}, verdicts compared "
          f"{total['verdicts']} (agree {total['agree']}, USE rejects {total['rejected']}, error in both {total['stop_ok']}, "
          f"not evaluated {total['unevaluated']}, states that break only subsets {total['subsets_only']}), refused {sum(refused.values())} "
          f"[{', '.join(f'{c}:{n}' for c, n in sorted(refused.items()))}], "
          + ", ".join(f"{c} {n}" for c, n in classes.items() if c != "BADMODEL" or n)
          + f", {seconds:.0f} s, {total['verdicts'] / seconds:.0f} verdicts/s")
    if any(classes[c] for c in CLASSES):
        return 1
    if compared * 2 < a.count or not total["verdicts"] or classes["BADMODEL"]:
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
