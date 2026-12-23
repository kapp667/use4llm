#!/usr/bin/env python3
"""Checks that the TLA+ the plugin generates gives USE's verdict where a value is undefined or a precondition is not true.

Usage: python3 -I undefined_check.py <USE home> <plugin jar> <tla2tools.jar> [--jobs N] [--keep DIR]
       [--seeds FIRST-LAST --shape INVARIANTS,DEPTH,STATEMENTS]

Each seed makes one model with random invariants over an object state. USE's `check` judges every invariant in the
initial state and after each call: one call of a `step="call"` operation for an even seed, two calls of a
`calls="1 reuse"` operation for an odd one. TLC runs the generated spec with one probe per invariant in the same
states. A probe that stops TLC is dropped and counted. Each process seed makes a process that calls a procedure with a
precondition, and USE's states under `step` are compared with the states TLC reaches. TLC stops with the name of the
precondition where USE refuses the call. A run fails on:
  SILENT  the spec says TRUE where USE does not say OK
  ALARM   the spec says not TRUE where USE says OK
  STATE   the object state after a call differs, or a process reaches other states
  PRE     USE refuses a call of a procedure and TLC runs it, or the reverse
  STOPPED TLC stops with an error that is not one of the explicit refusals below
  REFUSED the plugin leaves out a process that USE runs by steps
  NO SPEC the plugin writes no spec for the model
It also fails on a verdict it cannot read and on a run that takes too long.
It also fails when it compares fewer verdicts than the floor of the committed batch, so it cannot pass by comparing
nothing. The committed batch is fixed: the seeds below and no clock or unseeded randomness. SKILL.md has the grammar.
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

# The committed batch: (first seed, last seed, invariants, depth of an expression, statements per body).
BATCH = [(1000, 1029, 60, 3, 3), (2000, 2029, 60, 4, 3), (3000, 3029, 60, 3, 2)]
PROCESS_SEEDS = (4000, 4039)
# Floors of the committed batch, about 95% of the counts measured (SKILL.md).
FLOOR_COMPARED = 10300
FLOOR_NOT_OK = 7700
FLOOR_PROCESS_STATES = 80

# The TLC errors that are explicit refusals, so a probe that stops on one of them is counted and not a finding: a
# precondition of a query, which the plugin can evaluate where USE's quantifier has stopped, and `any` with several
# matches. Every other TLC error is a finding.
EXPECTED_STOPS = [r"Assert evaluated to FALSE; the second argument was: \"C::q\w: precondition pq\w failed\"",
                  r"Assert evaluated to FALSE; the second argument was: \"[^\"]* has several matches\""]

# String literals as (OCL text, value). The value is what USE reads: an escape of the OCL text is one character, and
# `a\tb` (a tab) differs from `a\\tb` (a backslash and a t), so a lost or doubled backslash changes a verdict.
STRINGS = [("''", ""), ("'a'", "a"), (r"'a\\b'", "a\\b"), (r"'a\\tb'", "a\\tb"), (r"'a\tb'", "a\tb"), (r"'\''", "'"),
           ("'\"'", '"')]
# The attributes whose values the state comparison reads. A String is compared with each literal.
ATTRS = ["x", "y", "u", "b", "w"]
TLA_TYPES = {"I": "Integer", "B": "Boolean", "C": "C", "S": "Set(Integer)", "Q": "Sequence(Integer)",
             "T": "Tuple(p : Integer, q : Boolean)", "M": "Map(Integer, Integer)", "O": "Set(C)", "X": "String"}


class Grammar:
    """Random OCL expressions. The type letters: I Integer, B Boolean, C an object, S a set of Integer, Q a sequence,
    T a tuple, M a map, W a set of Boolean, O a set of C, SS a set of sets, X String. d is the depth left, s the variables
    in scope as (name, type)."""

    def __init__(self, seed):
        self.rnd = random.Random(seed)
        self.names = 0
        self.queries = False
        # True inside a sortedBy key: the generated spec binds the same name twice for a sortedBy inside a sortedBy.
        self.in_key = False

    def pick(self, xs):
        return self.rnd.choice(xs)

    def var(self):
        self.names += 1
        return "v" + str(self.names)

    @staticmethod
    def of(s, t):
        return [v for v, x in s if x == t]

    def gen(self, t, d, s):
        return getattr(self, t)(d, s)

    def defined(self, t, text, other):
        """text, or other when text is undefined. It keeps a random model out of the two known gaps of the plugin."""
        v, op = self.var(), "->" if t in "SQ" else "."
        return f"(let {v} : {TLA_TYPES[t]} = {text} in if {v}{op}isUndefined() then {other} else {v} endif)"

    def common(self, t, d, s):
        """The forms that give a value of any type."""
        if self.rnd.random() < .35:
            return f"(if {self.B(d-1,s)} then {self.gen(t,d-1,s)} else {self.gen(t,d-1,s)} endif)"
        v, vt = self.var(), self.pick("IBCSQTMOX")
        return f"(let {v} : {TLA_TYPES[vt]} = {self.gen(vt,d-1,s)} in {self.gen(t,d-1,s+[(v,vt)])})"

    def I(self, d, s):
        rnd, pick = self.rnd, self.pick
        if d <= 0 or rnd.random() < .06:
            o = [str(rnd.randint(-2, 3)), "1"] + self.of(s, "I") * 2
            for v in self.of(s, "C"):
                o += [v + a for a in (".x", ".y", ".u", ".u")]
            for v in self.of(s, "T"):
                o += [v + ".p"] * 2
            for v in self.of(s, "P"):
                o += [v + ".k", v + ".j", v + ".j"]
            return pick(o)
        a = lambda: self.I(d - 1, s)
        k = rnd.randrange(30)
        if k == 24:
            return pick([f"{self.S(d-1,s)}->product({self.S(0,s)})->size()", f"{self.S(0,s)}->functions({self.S(0,s)})->size()",
                         f"{self.SS(d-1,s)}->select(w{d} | not w{d}->isUndefined())->flatten()->size()"])
        if k == 25 and not self.in_key:
            v = self.var()
            self.in_key = True
            key = self.defined("I", self.I(d - 1, s + [(v, "I")]), "0")
            self.in_key = False
            return f"{self.Q(d-1,s)}->sortedBy({v} | {key})->{pick(['first','last','size'])}()"
        if k == 26:
            return pick([f"{self.BG(d-1,s)}->size()", f"{self.BG(d-1,s)}->count({a()})"])
        if k == 27:
            v = self.var()
            body = self.defined("S", self.S(d - 1, s + [(v, "I")]), "Set{0}")
            return f"{self.S(d-1,s)}->collect({v} | {body})->asSet()->size()"
        if k > 27:
            return f"{self.X(d-1,s)}.size()"
        if k < 3:
            return f"({a()} {pick('+-*')} {a()})"
        if k < 5:
            return f"({a()} div {a()})"
        if k == 5:
            return f"({a()}).mod({a()})"
        if k < 8:
            return self.common("I", d, s)
        if k == 8:
            return f"{self.S(d-1,s)}->size()"
        if k == 9:
            return f"{pick([self.Q, self.Q, self.W, self.O])(d-1,s)}->size()"
        if k < 12:
            return f"{self.Q(d-1,s)}->{pick(['first','last'])}()"
        if k == 12:
            return f"{self.S(d-1,s)}->count({a()})"
        if k < 15:
            v = self.var()
            return f"{pick([self.S, self.Q])(d-1,s)}->any({v} | {self.B(d-1,s+[(v,'I')])})"
        if k == 15:
            return f"{self.T(d-1,s)}.p"
        if k == 16:
            return f"{self.M(d-1,s)}.get({a()})"
        if k == 17:
            return f"Bag{{{a()}, {a()}}}->count({a()})"
        if k == 18:
            return f"(- ({a()}))"
        if k == 19:
            return f"{self.C(d-1,s)}.{pick('xyu')}"
        if self.queries and k < 23:
            return f"{self.C(d-1,s)}.{pick(['qi','qj','qk'])}({a()})"
        return f"({a()} + 1)"

    def B(self, d, s):
        rnd, pick = self.rnd, self.pick
        if d <= 0 or rnd.random() < .04:
            o = ["true", "false"] + self.of(s, "B") * 2
            for v in self.of(s, "C"):
                o += [v + ".b", v + ".w", v + ".w"]
            for v in self.of(s, "T"):
                o += [v + ".q"]
            return pick(o)
        b, i = lambda: self.B(d - 1, s), lambda: self.I(d - 1, s)
        a = i
        k = rnd.randrange(39)
        if k > 36 and self.queries:
            # A query value that the body never reads: USE evaluates it, so a refused precondition makes it N/A.
            v, call = self.var(), f"{self.C(d-1,s)}.{pick(['qi','qj','qk'])}({a()})"
            return f"(let {v} : Integer = {call} in {b()})"
        if k < 5:
            return f"({i()} {pick(['<','<=','>','>='])} {i()})"
        if k < 9:
            t = pick("IIBCSQTMOXX")
            return f"({self.gen(t,d-1,s)} {pick(['=','<>'])} {self.gen(t,d-1,s)})"
        if k < 13:
            return f"({b()} {pick(['and','or','implies','xor'])} {b()})"
        if k < 15:
            return f"(not {b()})"
        if k < 19:
            t = pick("IBCSQTMOX")
            return f"({self.gen(t,d-1,s)}){'->' if t in 'SQO' else '.'}isUndefined()"
        if k < 21:
            return self.common("B", d, s)
        if k < 24:
            v = self.var()
            r, t = pick([(self.S, "I"), (self.S, "I"), (self.W, "B"), (self.O, "C"), (self.O, "C"), (self.SS, "S")])
            return f"{r(d-1,s)}->{pick(['exists','forAll'])}({v} | {self.B(d-1,s+[(v,t)])})"
        if k < 26:
            return f"{self.S(d-1,s)}->{pick(['includes','excludes'])}({i()})"
        if k == 26:
            return f"{self.W(d-1,s)}->{pick(['includes','excludes'])}({b()})"
        if k == 27:
            return f"{self.O(d-1,s)}->{pick(['includes','excludes'])}({self.C(d-1,s)})"
        if k == 28:
            return f"{pick([self.S, self.Q, self.W, self.O])(d-1,s)}->{pick(['isEmpty','notEmpty'])}()"
        if k == 29:
            return f"{self.S(d-1,s)}->includesAll({self.S(d-1,s)})"
        if k == 30:
            return f"{self.T(d-1,s)}.q"
        if k == 31:
            return f"{self.C(d-1,s)}.{pick('bw')}"
        if 33 < k < 37:
            return f"({self.X(d-1,s)} {pick(['=','<>'])} {self.X(d-1,s)})"
        if self.queries:
            return f"{self.C(d-1,s)}.{pick(['qb','qc'])}({pick(self.of(s,'I') + [self.I(d-1,s)])})"
        return f"(not {b()})"

    def X(self, d, s):
        o = [self.pick([text for text, _ in STRINGS])] + self.of(s, "X") * 2 + [v + ".t" for v in self.of(s, "C")] * 3
        if d <= 0 or self.rnd.random() < .5:
            return self.pick(o)
        if self.rnd.random() < .4:
            return self.common("X", d, s)
        return f"{self.X(d-1,s)}.concat({self.X(0,s)})"

    def C(self, d, s):
        o = self.of(s, "C")
        if d <= 0 or self.rnd.random() < .5:
            return self.pick(o + [v + ".o" for v in o] * 2) if o else "C.allInstances()->any(z | z.main)"
        if self.rnd.random() < .5:
            return self.common("C", d, s)
        v = self.var()
        return f"{self.O(d-1,s)}->any({v} | {v}.main and {self.B(d-1,s+[(v,'C')])})"

    def S(self, d, s):
        a = lambda: self.I(d - 1, s)
        k = self.rnd.randrange(16)
        if d <= 0 or k < 4:
            return self.pick([f"Set{{{self.I(min(d-1,1),s)}, {self.I(0,s)}}}", f"Set{{{self.I(0,s)}}}"] + self.of(s, "S")
                             + [v + ".s" for v in self.of(s, "C")] * 2)
        if k < 6:
            return f"{self.S(d-1,s)}->including({a()})"
        if k < 8:
            return f"{self.S(d-1,s)}->{self.pick(['union','intersection'])}({self.S(d-1,s)})"
        if k == 8:
            return f"({self.S(d-1,s)} - {self.S(d-1,s)})"
        if k < 11:
            v = self.var()
            return f"{self.S(d-1,s)}->{self.pick(['select','reject'])}({v} | {self.B(d-1,s+[(v,'I')])})"
        if k == 11:
            return self.common("S", d, s)
        if k == 12:
            return f"{self.M(d-1,s)}.keys()"
        if k == 13:
            return f"Set{{({self.I(0,s)})..({self.I(0,s)})}}"
        r, t = self.pick([(self.S, "I"), (self.O, "C")])
        v = self.var()
        return f"{r(d-1,s)}->collect({v} | {self.I(d-1,s+[(v,t)])})->asSet()"

    def W(self, d, s):
        if d > 0 and self.rnd.random() < .3:
            return f"{self.W(d-1,s)}->union({self.W(d-1,s)})"
        return f"Set{{{self.B(min(d-1,1),s)}, {self.B(0,s)}}}"

    def O(self, d, s):
        k = self.rnd.randrange(6)
        if d <= 0 or k < 2:
            return self.pick(["C.allInstances()"] + self.of(s, "O"))
        if k < 4:
            return f"Set{{{self.C(d-1,s)}, {self.C(0,s)}}}"
        v = self.var()
        return f"{self.O(d-1,s)}->{self.pick(['select','reject'])}({v} | {self.B(d-1,s+[(v,'C')])})"

    def SS(self, d, s):
        return self.pick([f"Set{{{self.S(d-1,s)}, {self.S(0,s)}}}", f"Set{{{self.I(0,s)}, 1}}->powerset()"])

    def Q(self, d, s):
        k = self.rnd.randrange(9)
        if d <= 0 or k < 3:
            return self.pick([f"Sequence{{{self.I(min(d-1,1),s)}, {self.I(0,s)}}}", f"Sequence{{{self.I(0,s)}}}"] + self.of(s, "Q"))
        if k == 3:
            return f"{self.Q(d-1,s)}->append({self.I(d-1,s)})"
        if k == 4:
            return f"{self.Q(d-1,s)}->union({self.Q(d-1,s)})"
        if k == 5:
            return f"{self.Q(d-1,s)}->subSequence({self.I(0,s)}, {self.I(0,s)})"
        if k == 6:
            return self.common("Q", d, s)
        v = self.var()
        return f"{self.Q(d-1,s)}->{self.pick(['select','reject'])}({v} | {self.B(d-1,s+[(v,'I')])})"

    def BG(self, d, s):
        if d > 0 and self.rnd.random() < .5:
            return f"{self.BG(d-1,s)}->union({self.pick([self.BG, self.S])(d-1,s)})"
        return f"Bag{{{self.I(d-1,s)}, {self.I(0,s)}}}"

    def T(self, d, s):
        if d > 0 and self.rnd.random() < .25:
            return self.common("T", d, s)
        return self.pick([f"Tuple{{p = {self.I(d-1,s)}, q = {self.B(d-1,s)}}}"] + self.of(s, "T"))

    def M(self, d, s):
        if d > 0 and self.rnd.random() < .5:
            return self.pick([self.common("M", d, s), f"{self.M(d-1,s)}.put({self.I(d-1,s)}, {self.I(d-1,s)})"])
        return self.pick([f"Map{{{self.I(0,s)} |-> {self.I(d-1,s)}}}", f"Map{{1 |-> {self.I(0,s)}, 2 |-> {self.I(0,s)}}}"]
                         + self.of(s, "M"))

    def F(self, d, s):
        """A formula with oclIsEnabled()."""
        k = self.rnd.randrange(10)
        ps = self.of(s, "P")
        if d <= 0 or k < 2:
            return self.pick([self.pick(ps) + ".oclIsEnabled()"] * 2 + [self.B(min(d, 2), s)] * 2 + [f"({self.pick(ps)}.j > 0)"])
        if k < 4:
            return f"(not {self.F(d-1,s)})"
        if k < 9:
            return f"({self.F(d-1,s)} {self.pick(['and','or','implies'])} {self.F(d-1,s)})"
        v = self.var()
        return f"P.allInstances()->{self.pick(['exists','forAll'])}({v} | {self.F(d-1,s+[(v,'P')])})"

    def body(self, n, s, d):
        pick = self.pick
        out = []
        for _ in range(n):
            r = self.rnd.random()
            if r < .2:
                out.append(f"l1 := {self.I(d,s)}")
            elif r < .3:
                out.append(f"lb := {self.B(d,s)}")
            elif r < .55:
                out.append(f"{pick(['self','self','d'])}.{pick('xyu')} := {self.I(d,s)}")
            elif r < .65:
                out.append(f"self.{pick('bw')} := {self.B(d,s)}")
            elif r < .73:
                out.append(f"self.s := {self.S(d,s)}")
            elif r < .8:
                out.append(f"{pick(['self','d'])}.t := {self.X(d,s)}")
            elif r < .9:
                out.append(f"{pick(['self','d'])}.o := {self.C(d,s)}")
            else:
                one = lambda: ";\n    ".join(self.body(1, s, d - 1))
                out.append(f"if {self.B(d,s)} then {one()} else {one()} end")
        return out


def parts(seed, invariants, depth, statements):
    """The random parts of the model of a seed. Shrinking removes entries from the lists."""
    g = Grammar(seed)
    sc = [("self", "C"), ("d", "C"), ("l1", "I"), ("lb", "B")]
    qs = [("self", "C"), ("a", "I")]
    # A query call that USE refuses stays on USE's call stack, and oclIsEnabled() is then N/A in every later check, so a
    # model has preconditions on its queries or invariants with oclIsEnabled(), not both.
    pre_queries = g.rnd.random() < .5
    pre = lambda name: g.pick(["", "" if not pre_queries else
                               f"\n    pre {name}: {g.pick(['a > 0','self.x < 2','a = self.u','not self.w','self.main'])}"])
    queries = [f"  {n}(a : Integer) : {t} = {f(2,qs)}{pre('p' + n)}\n\n" for n, t, f in
               [("qi", "Integer", g.I), ("qj", "Integer", g.I), ("qk", "Integer", g.I), ("qb", "Boolean", g.B),
                ("qc", "Boolean", g.B)]]
    act = g.body(statements, sc, 2)
    setup = g.body(statements, sc, 2)
    apre = g.pick(["", "", "\n    pre more: " + g.B(2, [("self", "C")])])
    x0, x1 = g.rnd.randint(-1, 3), g.rnd.randint(0, 2)
    ipre = "" if g.rnd.random() >= .15 else "\n    pre init: " + g.B(2, [("self", "C")])
    reuse = seed % 2 == 1
    if reuse:
        # The second call must start with the declared variables undefined, as the first did.
        act = ["self.y := l1"] + act + [f"l1 := {g.I(2, sc)}"]
    if g.rnd.random() < .8:
        setup.insert(0, f"self.t := {g.pick([text for text, _ in STRINGS])}")
    if g.rnd.random() < .8:
        setup.insert(0, f"d.t := {g.pick([text for text, _ in STRINGS])}")
    g.queries = True
    invs = []
    for k in range(invariants):
        if not pre_queries and g.rnd.random() < .3:
            invs.append(f"context {g.pick(['p','p, r'])} : P inv I{k}: {g.F(3,[('p','P')])}")
            continue
        vs = g.pick([["a"], ["a", "b"], []])
        s = [(v, "C") for v in (vs or ["self"])]
        invs.append(f"context {', '.join(vs) + ' : ' if vs else ''}C inv I{k}: {g.B(depth,s)}")
    return {"queries": queries, "act": act, "setup": setup, "apre": apre, "ipre": ipre, "x": (x0, x1), "reuse": reuse,
            "invs": invs}


def render(p):
    join = lambda stmts: "".join(f";\n    {x}" for x in stmts)
    x0, x1 = p["x"]
    tla, limit = ('calls="1 reuse"', 2) if p["reuse"] else ('step="call"', 1)
    return f'''@tla(init="C::setup", invariants="every-state")
model M

@tla(objects="3")
class C
attributes
  x : Integer
  y : Integer init: 1
  u : Integer
  b : Boolean init: false
  w : Boolean
  o : C
  s : Set(Integer)
  t : String
  main : Boolean init: false
  n : Integer init: 0
operations
{"".join(p["queries"])}  setup()
  begin
    declare d : C, l1 : Integer, lb : Boolean, p : P;
    p := new P; p.k := 1; p := new P;
    d := new C;
    d.x := {x0};
    self.main := true;
    self.x := {x1}{join(p["setup"])}
  end{p["ipre"]}

  @tla({tla})
  act()
  begin
    declare d : C, l1 : Integer, lb : Boolean;
    d := self;
    self.n := self.n + 1{join(p["act"])}
  end
    pre once: self.main and self.n < {limit}{p["apre"]}
end

@tla(objects="2")
class P
attributes
  k : Integer init: 0
  j : Integer
operations
  process run()
  begin
    label A: await self.k = 1;
    self.k := 2
  end
end

constraints
''' + "\n".join(p["invs"]) + "\n"


def tla_string(value):
    """A TLA+ literal of a value, written here and not by the plugin."""
    return '"' + value.replace("\\", "\\\\").replace('"', '\\"').replace("\t", "\\t") + '"'


class Run:
    """One model through USE and through the plugin and TLC, in one folder."""

    def __init__(self, home, tlc_jar, folder, text):
        self.home, self.jar, self.folder = home, tlc_jar, folder
        shutil.rmtree(folder, ignore_errors=True)
        os.makedirs(folder)
        self.write("m.use", text)

    def write(self, name, text):
        with open(os.path.join(self.folder, name), "w", encoding="utf-8") as fh:
            fh.write(text)

    def read(self, name):
        with open(os.path.join(self.folder, name), encoding="utf-8") as fh:
            return fh.read()

    def java(self, args, cwd, timeout):
        r = subprocess.run(["java", "-XX:TieredStopAtLevel=1", "-Djava.io.tmpdir=" + self.folder] + args, cwd=cwd,
                           capture_output=True, text=True, stdin=subprocess.DEVNULL, timeout=timeout)
        return re.sub(r"Picked up.*\n", "", r.stdout + r.stderr)

    def use(self, commands):
        self.write(commands + ".cmd", self.commands[commands])
        out = self.java(["-Xss512m", "-jar", os.path.join(self.home, "lib", "use-gui.jar"), "-H=" + self.home, "-nogui",
                         "-nr", os.path.join(self.folder, "m.use"), os.path.join(self.folder, commands + ".cmd")],
                        self.folder, 300)
        self.write(commands + ".txt", out)
        return out

    def tlc(self, module, config):
        out = self.java(["-Xss64m", "-XX:+UseParallelGC", "-cp", self.jar, "tlc2.TLC", "-workers", "1", "-metadir",
                         os.path.join(self.folder, "md"), "-config", config, module], os.path.join(self.folder, "out"), 300)
        self.write("tlc.txt", out)
        # TLC wraps a long value over indented lines: join them.
        return re.sub(r"\n[ \t]+", " ", out)


def reason(output):
    errors = re.findall(r"Error: (.*(?:\n(?!Error|\d+ states).*){0,4})", output)
    return " ".join(errors)[:600].replace("\n", " ")


MAIN = "(CHOOSE z \\in C : C_main[z] = TRUE)"


def judge(home, tlc_jar, folder, text, invariants, calls):
    """Findings as (kind, invariant index or None, detail), and the counts of one model. `calls` calls of act."""
    run = Run(home, tlc_jar, folder, text)
    # `n` counts the calls that ran, so a call that only one side runs shows in the state.
    state = [(f"z.n = {i}", "C_n[{}] = " + str(i), w) for i in (1, 2) for w in ("true", "false")]
    for a in ATTRS:
        state += [(f"z.{a}", "C_{}[{{}}]".format(a), w) for w in ("true", "false")]
    for ocl, value in STRINGS:
        state += [(f"z.t = {ocl}", "(C_t[{}] = " + tla_string(value) + ")", w) for w in ("true", "false")]
    q = "\n".join(f"?C.allInstances()->select(z|z.main = {w})->collect(z|{e})" for e, _, w in state)
    # `c` continues after a refused call, so the next command runs. USE answers it with an error when nothing paused.
    observe = f"{q}\ncheck\n"
    run.commands = {"u": f"!new C('c0')\n!c0.setup()\nc\n{observe}" + f"!c0.act()\nc\n{observe}" * calls,
                    "t": f"tla {folder}/out\n"}
    uo = run.use("u")
    to = run.use("t")
    counts = {"compared": 0, "not_ok": 0, "stopped": 0, "stopped_ok": 0, "steps": 0, "kept": 0, "invariants": len(invariants),
              "init_refused": 0}
    if not os.path.exists(os.path.join(folder, "out", "M.tla")):
        return [("NO SPEC", None, (uo + to)[-600:])], counts
    spec = run.read("out/M.tla")
    next_action = "C_act_next" if re.search(r"^C_act_next ==", spec, re.M) else "C_act"
    have = [k for k in range(len(invariants)) if re.search(rf"^I{int(inv_number(invariants[k]))} ==", spec, re.M)]
    numbers = [inv_number(invariants[k]) for k in have]
    counts["kept"] = len(numbers)
    cfg = re.split(r"\n(?=(?:SPECIFICATION|INIT|INVARIANT))", run.read("out/M.cfg"))[0]
    values = ", ".join(tla.format("mm" if w == "true" else "dd") for _, tla, w in state)

    def probe(keys):
        p = "---- MODULE Probe ----\nEXTENDS M\n"
        p += f'PV == LET mm == {MAIN} dd == CHOOSE z \\in C : C_main[z] # TRUE IN PrintT(<<"ST", C_n[mm], {values}>>)\n'
        p += "".join(f'P{k} == PrintT(<<"GO", C_n[{MAIN}], {k}>>) /\\ PrintT(<<"INV", C_n[{MAIN}], {k}, I{k}>>)\n' for k in keys)
        run.write("out/Probe.tla", p + "====\n")
        run.write("out/Probe.cfg", cfg + f"\nINIT Init\nNEXT {next_action}\nCHECK_DEADLOCK FALSE\nINVARIANT PV\n"
                  + "".join(f"INVARIANT P{k}\n" for k in keys))
        return run.tlc("Probe.tla", "Probe.cfg")

    truth, states, loud, live, findings = {}, {}, {}, list(numbers), []
    if "precondition in operation call `C::setup" in uo:
        # USE refuses the init operation, so the spec must stop in the initial state.
        out = probe([])
        if not ('<<"ST"' not in out and re.search(r"second argument was:\s*\"C::setup: assertion 'precondition init' failed", out)):
            findings.append(("SILENT", None, f"USE refuses setup(), the spec does not stop on its precondition: {reason(out)}"))
        counts["init_refused"] = 1
        return findings, counts
    step_error = False
    while True:
        out = probe(live)
        for st, k, v in re.findall(r'<<"INV", (\d+), (\d+), (\w+)>>', out):
            truth[int(st), int(k)] = v == "TRUE"
        for st, v in re.findall(r'<<\s*"ST",\s*(\d+),\s*(.*?)\s*>>', out):
            states[int(st)] = [z.strip() for z in v.split(",")]
        if "No error has been found" in out:
            break
        go = re.findall(r'<<"GO", (\d+), (\d+)>>', out)
        if go and (int(go[-1][0]), int(go[-1][1])) not in truth:
            st, k = map(int, go[-1])
            loud[st, k] = reason(out)
            live.remove(k)
            continue
        step_error = True
        counts["steps"] += 1
        if not expected_stop(reason(out)):
            findings.append(("STOPPED", None, f"TLC stopped before or at the step: {reason(out)}"))
        break
    by_number = {inv_number(t): t for t in invariants}
    for st, part in enumerate(re.split(r"checking invariants\.\.\.", uo)[1:]):
        if step_error and st > 0:
            break
        verdicts = use_verdicts(part)
        if len(verdicts) != len(invariants):
            findings.append(("UNREADABLE", None, f"state {st}: {len(verdicts)} of {len(invariants)} verdicts of USE read"))
        for k, v in verdicts.items():
            key = (st, k)
            if key in loud:
                counts["stopped"] += 1
                counts["stopped_ok"] += v == "OK"
                if not expected_stop(loud[key]):
                    findings.append(("STOPPED", k, f"state {st}, USE says {v}: {loud[key]}"))
                continue
            if key not in truth:
                continue
            counts["compared"] += 1
            counts["not_ok"] += v != "OK"
            if truth[key] != (v == "OK"):
                findings.append(("SILENT" if truth[key] else "ALARM", k, f"state {st}: USE says {v}, the spec says "
                                 f"{'TRUE' if truth[key] else 'not TRUE'}"))
    vals = re.findall(r"-> (Bag\{.*?\}) : ", uo)
    for st in range(len(vals) // len(state)):
        got = [re.sub(r"^\w+\{(.*)\}$", r"\1", z) for z in vals[st * len(state):(st + 1) * len(state)]]
        got = [{"true": "TRUE", "false": "FALSE", "Undefined": "Undef", "null": "Undef"}.get(z, z) for z in got]
        if step_error and st not in states:
            continue
        # A call that USE refuses leaves the state, and the spec has no successor.
        ran = st == 0 or st in states
        want = got if ran else states[max(k for k in states if k < st)] if states else None
        have_values = states.get(st) if ran else got
        if have_values != want:
            diff = [f"{state[i][0]} (main={state[i][2]}): USE {w}, TLC {t}" for i, (w, t) in
                    enumerate(zip(want or [], have_values or [])) if w != t]
            findings.append(("STATE", None, f"state {st}: " + ("; ".join(diff[:5]) or f"USE {got}, TLC {states.get(st)}")))
    return findings, counts


def use_verdicts(part):
    """The verdicts of one `check`, by invariant number. USE can print a warning between the name of an invariant and
    its verdict, so the verdict is the first line that ends an entry with one of the three words."""
    verdicts = {}
    for entry in re.split(r"checking invariant \(", part)[1:]:
        name = re.match(r"\d+\) `\w+::I(\d+)':", entry)
        verdict = re.search(r"(?:': |^)(OK|FAILED|N/A)\.?$", entry, re.M)
        if name and verdict:
            verdicts[int(name.group(1))] = verdict.group(1)
    return verdicts


def inv_number(text):
    return int(re.search(r" inv I(\d+):", text).group(1))


def expected_stop(message):
    return any(re.search(x, message) for x in EXPECTED_STOPS)


def shrink(home, tlc_jar, folder, p, kind, number):
    """Removes the other invariants, then statements, queries and the precondition, while the same kind of finding stays."""
    def fails(candidate):
        try:
            findings, _ = judge(home, tlc_jar, folder, render(candidate), candidate["invs"], 2 if candidate["reuse"] else 1)
        except subprocess.TimeoutExpired:
            return False
        return any(k == kind and (number is None or n == number) for k, n, _ in findings)

    best = dict(p, invs=[t for t in p["invs"] if number is None or inv_number(t) == number])
    if number is None:
        best["invs"] = []
    if not fails(best):
        return p
    for key in ("act", "setup", "queries"):
        i = len(best[key]) - 1
        while i >= 0:
            candidate = dict(best, **{key: best[key][:i] + best[key][i + 1:]})
            if fails(candidate):
                best = candidate
            i -= 1
    for key in ("apre", "ipre"):
        if best[key] and fails(dict(best, **{key: ""})):
            best[key] = ""
    return best


# Process seeds: a process that calls a procedure twice. The precondition of the procedure, its arguments and the
# labelling of its body are random.
PROCEDURE_PRES = ["self.k < 1", "self.k < 2", "self.j.isUndefined()", "self.j <> a", "a > 0", "a = self.m",
                  "self.k + a < 2", "self.m div self.k >= 0", "self.j > a", "not (a < self.k)", "a < 2"]
PROCEDURE_ARGS = ["0", "1", "2", "self.k", "self.j", "self.m"]
# The last one breaks a labelling rule of USE: a procedure starts with a label, and USE refuses the call otherwise. The
# plugin then leaves the process out of the spec and says so, which is the only case where the judge accepts that.
PROCEDURE_BODIES = ["label G: self.j := a; self.k := self.k + 1"] * 3 + ["self.j := a; label G: self.k := self.k + 1"]
STEPS = 6


def process_model(seed):
    rnd = random.Random(seed)
    first, second = rnd.choice(PROCEDURE_ARGS), rnd.choice(PROCEDURE_ARGS)
    return f"""@tla(init="C::setup", invariants="every-state")
model M

@tla(objects="1")
class C
operations
  setup()
  begin
    declare p : P;
    p := new P
  end
end

@tla(objects="1")
class P
attributes
  k : Integer init: 0
  j : Integer
  m : Integer init: {rnd.randint(0, 1)}
operations
  process run()
  begin
    label A: self.go({first});
    label B: self.go({second});
    label D: self.m := self.m + 1
  end
  go(a : Integer)
  begin
    {rnd.choice(PROCEDURE_BODIES)}
  end
    pre gp: {rnd.choice(PROCEDURE_PRES)}
end

constraints
context P inv T: true
"""


def judge_process(home, tlc_jar, folder, text):
    """Findings and counts: USE's states of `step` against the states of TLC's graph of the generated spec."""
    run = Run(home, tlc_jar, folder, text)
    observe = "".join(f"?P.allInstances()->collect({a})\n" for a in "kjm") + "step\n"
    run.commands = {"u": "!new C('c0')\n!c0.setup()\n" + observe + f"step P1\nc\n{observe}" * STEPS, "t": f"tla {folder}/out\n"}
    uo = run.use("u")
    to = run.use("t")
    counts = {"process": 1, "process_states": 0, "removed": 0}
    if not os.path.exists(os.path.join(folder, "out", "M.tla")):
        return [("NO SPEC", None, (uo + to)[-600:])], counts
    spec = run.read("out/M.tla")
    if "P_run_pc" not in spec:  # the plugin leaves the process out, with its message
        counts["removed"] = 1
        if re.search(r"go\(a : Integer\)\n  begin\n    label ", text) or "GENERATED_PARTIAL" not in to:
            return [("REFUSED", None, f"the plugin leaves out a process that USE runs by steps: {to[-300:]}")], counts
        return [], counts
    vals = [re.sub(r"Undefined|null", "Undef", v) for v in re.findall(r"-> Bag\{(.*?)\} : ", uo)]
    listing = r"^u\.cmd> step\nProcess P1 (?:at label (\w+).*|is (done))\.$"  # a bare `step`, not `step P1`
    labels = ["Done" if done else label for label, done in re.findall(listing, uo, re.M)]
    if len(labels) != STEPS + 1 or len(vals) != 3 * (STEPS + 1):
        return [("UNREADABLE", None, uo[-600:])], counts
    use = {tuple(vals[3 * i:3 * i + 3]) + (labels[i],) for i in range(STEPS + 1)}
    names = ["P_k[p]", "P_j[p]", "P_m[p]", "P_run_pc[p]"]
    probe = ("---- MODULE Probe ----\nEXTENDS M\nRow == LET p == CHOOSE p \\in P : TRUE IN PrintT(<<\"S\", "
             + ", ".join(names) + ">>)\n====\n")
    cfg = re.split(r"\n(?=(?:SPECIFICATION|INIT|INVARIANT))", run.read("out/M.cfg"))[0]
    run.write("out/Probe.tla", probe)
    run.write("out/Probe.cfg", cfg + "\nINIT Init\nNEXT Next\nCHECK_DEADLOCK FALSE\nINVARIANT Row\n")
    out = run.tlc("Probe.tla", "Probe.cfg")
    # USE reports a call whose precondition is not true and undoes the step. TLC stops on that call and on no other.
    refused = "Error: precondition false in operation call `P::go(" in uo
    if refused != ('"P::go: precondition gp failed"' in out):
        return [("PRE", None, f"USE {'refuses a call' if refused else 'runs every call'}, TLC says {reason(out) or 'no error'}")], counts
    if not refused and "No error has been found" not in out:
        return [("STOPPED", None, reason(out) or out[-400:])], counts
    tlc = {tuple(x.strip().strip('"') for x in row.split(",")) for row in re.findall(r'<<\s*"S",\s*(.*?)\s*>>', out)}
    counts["process_states"] = len(tlc)
    if use != tlc:
        return [("STATE", None, f"USE reaches {sorted(use)}, TLC reaches {sorted(tlc)}")], counts
    return [], counts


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
    ap.add_argument("--seeds", help="FIRST-LAST, a batch other than the committed one, with --shape")
    ap.add_argument("--shape", default="60,3,3", help="INVARIANTS,DEPTH,STATEMENTS of the batch of --seeds")
    args = ap.parse_args()
    for path in (args.use_home, args.plugin_jar, args.tlc_jar):
        if not os.path.exists(path):
            print(f"missing input: {path}")
            return 2
    batch = BATCH
    if args.seeds:
        first, last = map(int, args.seeds.split("-"))
        batch = [(first, last, *map(int, args.shape.split(",")))]
    plan = [(seed, ni, d, bd) for first, last, ni, d, bd in batch for seed in range(first, last + 1)]
    processes = [] if args.seeds else list(range(PROCESS_SEEDS[0], PROCESS_SEEDS[1] + 1))
    work = os.path.abspath(args.keep) if args.keep else tempfile.mkdtemp(prefix="undefined-")
    os.makedirs(work, exist_ok=True)
    home = scratch_home(os.path.abspath(args.use_home), os.path.abspath(args.plugin_jar), work)
    tlc_jar = os.path.abspath(args.tlc_jar)

    def one(item):
        seed, ni, d, bd = item
        p = parts(seed, ni, d, bd)
        folder = os.path.join(work, str(seed))
        try:
            findings, counts = judge(home, tlc_jar, folder, render(p), p["invs"], 2 if p["reuse"] else 1)
        except subprocess.TimeoutExpired as e:
            findings, counts = [("TIMEOUT", None, str(e))], {}
        if not args.keep:
            shutil.rmtree(folder, ignore_errors=True)
        return item, p, findings, counts

    def one_process(seed):
        folder = os.path.join(work, str(seed))
        try:
            findings, counts = judge_process(home, tlc_jar, folder, process_model(seed))
        except subprocess.TimeoutExpired as e:
            findings, counts = [("TIMEOUT", None, str(e))], {}
        if not args.keep:
            shutil.rmtree(folder, ignore_errors=True)
        return seed, findings, counts

    try:
        with ThreadPoolExecutor(max_workers=args.jobs) as pool:
            results = list(pool.map(one, plan))
            process_results = list(pool.map(one_process, processes))
        total = {k: sum(c.get(k, 0) for *_, c in results) for k in
                 ("compared", "not_ok", "stopped", "stopped_ok", "steps", "kept", "invariants", "init_refused")}
        behaviour = {k: sum(c.get(k, 0) for *_, c in process_results) for k in ("process", "process_states", "removed")}
        failing = [(item, p, f) for item, p, findings, _ in results for f in findings]
        for item, _, (kind, number, detail) in failing[:20]:
            print(f"seed {item[0]} {kind}" + (f" I{number}" if number is not None else "") + f": {detail[:300]}")
        print(f"{len(plan)} seeds: {total['compared']} verdicts compared, {total['not_ok']} of them not OK in USE, "
              f"{total['kept']} of {total['invariants']} invariants in the spec, TLC stopped {total['stopped']} probes "
              f"({total['stopped_ok']} where USE says OK) and {total['steps']} steps, {total['init_refused']} models whose "
              f"init USE refuses")
        process_failing = [(seed, f) for seed, findings, _ in process_results for f in findings]
        for seed, (kind, _, detail) in process_failing[:10]:
            print(f"seed {seed} {kind}: {detail[:300]}")
        print(f"{behaviour['process']} process models: {behaviour['process_states']} states compared, "
              f"{behaviour['removed']} with the process left out of the spec")
        line_break = check_line_break(home, tlc_jar, os.path.join(work, "line-break"))
        print(line_break[1])
        if failing:
            # The finding with the shortest invariant makes the smallest model to shrink.
            def size(x):
                _, p, (_, number, _) = x
                return (len(next((t for t in p["invs"] if inv_number(t) == number), "")) if number is not None else 10**9,
                        len(render(p)))
            item, p, (kind, number, detail) = min(failing, key=size)
            small = shrink(home, tlc_jar, os.path.join(work, "smallest"), p, kind, number)
            print(f"smallest failing model, seed {item[0]} shape {item[1]},{item[2]},{item[3]}, {kind}: {detail[:600]}")
            print(render(small))
        if process_failing:
            seed, (kind, _, detail) = min(process_failing, key=lambda x: (len(process_model(x[0])), x[0]))
            print(f"smallest failing process model, seed {seed}, {kind}: {detail[:600]}")
            print(process_model(seed))
        floor_ok = bool(args.seeds) or (total["compared"] >= FLOOR_COMPARED and total["not_ok"] >= FLOOR_NOT_OK
                                        and behaviour["process_states"] >= FLOOR_PROCESS_STATES)
        if not floor_ok:
            print(f"FAIL below the floor of {FLOOR_COMPARED} verdicts compared, {FLOOR_NOT_OK} not OK in USE and "
                  f"{FLOOR_PROCESS_STATES} process states")
        if failing or process_failing or not floor_ok or not line_break[0]:
            print(f"FAIL {len(failing) + len(process_failing)} findings")
            return 1
        print(f"PASS {total['compared']} verdicts equal")
        return 0
    finally:
        shutil.rmtree(home, ignore_errors=True)
        if not args.keep:
            shutil.rmtree(work, ignore_errors=True)


LINE_BREAK = r"""@tla(init="C::setup", invariants="every-state")
model LineBreak

@tla(objects="1")
class C
attributes
  t : String
  n : Integer init: 0
operations
  setup()
  begin
    self.t := 'a\nb'
  end
  @tla(step="call")
  act()
  begin
    self.n := 1
  end
    pre once: self.n = 0
end

constraints
context C inv Same: self.t = 'a\nb' and self.t <> 'ab' and self.t.size() = 3
context C inv Wrong: self.t.size() = 2
"""


def check_line_break(home, tlc_jar, folder):
    """A string with a line break cannot sit in a random model: the generated spec does not parse (SKILL.md). So it has
    a fixed model: USE accepts Same and refuses Wrong, and the plugin must report that or refuse, never pass."""
    run = Run(home, tlc_jar, folder, LINE_BREAK)
    run.commands = {"u": "!new C('c')\n!c.setup()\ncheck\n", "t": f"tla -check -tlc {tlc_jar} {folder}/out\n"}
    uo, to = run.use("u"), run.use("t")
    use_ok = re.search(r"C::Same': OK", uo) and re.search(r"C::Wrong': FAILED", uo)
    if use_ok and "Error: tla: INVARIANT_VIOLATED Wrong after 0 steps" in to:
        return True, "line break: the spec gives USE's verdict"
    if use_ok and "Error: tla: TLC_OUTPUT_UNKNOWN" in to:
        return True, "line break: the spec does not parse, and tla -check says TLC_OUTPUT_UNKNOWN (known gap)"
    return False, f"FAIL line break: USE {uo[-300:]!r}, the plugin {to[-300:]!r}"


if __name__ == "__main__":
    sys.exit(main())
