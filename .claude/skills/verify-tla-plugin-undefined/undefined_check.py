#!/usr/bin/env python3
"""Checks that the TLA+ the plugin generates gives USE's verdict where a value is undefined, a precondition is not true,
a value is never read, two names meet, a constant cannot go into the cfg, or two kinds of value are compared.

Usage: python3 -I undefined_check.py <USE home> <plugin jar> <tla2tools.jar> [--jobs N] [--keep DIR]
       [--seeds FIRST-LAST --shape INVARIANTS,DEPTH,STATEMENTS]

Each seed makes one model with constants and random invariants over an object state. USE's `check` judges every
invariant in the initial state and after each call: one call of a `step="call"` operation for an even seed, two calls of
a `calls="1 reuse"` operation for an odd one. TLC runs the generated spec with one probe per invariant in the same
states. A probe that stops TLC is dropped and counted. Each process seed makes a process that calls a procedure with a
precondition, and USE's states under `step` are compared with the states TLC reaches. Each equality seed makes a call
model whose invariants and body compare values that expressions of two types built. Each init seed makes an init
operation of statements that USE can refuse, and the initial state of the spec is compared with USE's state, or both
refuse. A run fails on:
  SILENT  the spec says TRUE where USE does not say OK, starts where USE refuses the init operation, or does not say
          why it has no state
  ALARM   the spec says not TRUE where USE says OK
  STATE   the object state after a call differs, or a process reaches other states
  STOPPED TLC stops with an error that is not one of the explicit refusals below
  REFUSED the plugin leaves out a process that USE runs by steps
  NO SPEC the plugin writes no spec for the model
It also fails on a verdict it cannot read and on a run that takes too long.
It also fails when it compares less than a floor of the committed batch, so it cannot pass by comparing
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
# The equality models, see equality_parts, and the init models, see init_statements.
EQUALITY_SEEDS = (5000, 5011)
EQUALITY_INVARIANTS = 40
INIT_SEEDS = (6000, 6039)
# Floors of the committed batch, about 95% of the counts measured (SKILL.md).
FLOOR_COMPARED = 8800
FLOOR_NOT_OK = 6000
FLOOR_PROCESS_STATES = 80
FLOOR_EQUALITY_COMPARED = 425
FLOOR_EQUALITY_NOT_OK = 270
FLOOR_INIT_STATES = 18
FLOOR_INIT_REFUSED = 20

# The TLC errors that are explicit refusals, so a probe that stops on one of them is counted and not a finding: a
# precondition of a query, which the plugin can evaluate where USE's quantifier has stopped, and `any` with several
# matches. Every other TLC error is a finding.
EXPECTED_STOPS = [r"Assert evaluated to FALSE; the second argument was: \"(C::q\w|P::g): precondition p\w+ failed\"",
                  r"Assert evaluated to FALSE; the second argument was: \"[^\"]* has several matches\""]
# The known gap of a class with a one-letter name: C_1 is a typed model value, and TLC stops when it compares it with a
# value of another kind. The plugin's `<>` reads no element type, so such a comparison can reach TLC. A probe of an
# invariant with `<>` that stops on this is counted and not a finding.
ONE_LETTER_STOP = r"equality of (the )?typed model value C_\d and (the )?non-model value"

# String literals as (OCL text, value). The value is what USE reads: an escape of the OCL text is one character, and
# `a\tb` (a tab) differs from `a\\tb` (a backslash and a t), so a lost or doubled backslash changes a verdict.
STRINGS = [("''", ""), ("'a'", "a"), (r"'a\\b'", "a\\b"), (r"'a\\tb'", "a\\tb"), (r"'a\tb'", "a\tb"), (r"'\''", "'"),
           ("'\"'", '"'), (r"'a\nb'", "a\nb"), (r"'a\rb'", "a\rb")]
# The names that locals, parameters, iterators and `let` variables take, besides fresh ones, so that they shadow each
# other and meet the names that the plugin makes.
NAMES = ["Done", "Idle", "pc", "next", "x", "v", "a", "b", "i", "j", "k", "s", "m", "e", "o", "r", "p", "it", "Lt",
         "stack", "vars", "C", "$e", "t", "await_1", "self", "C_x", "_x"]
# The values of each constant. TLC's cfg holds a natural number, a Boolean and a plain ASCII string. The module has to
# define every other value.
CONSTANTS = {"TN": ("String", ["'a'", r"'a\nb'", r"'\\'", "'\"'", r"'\t'", "'~{}<->'"]), "BN": ("Boolean", ["true", "false"]),
             "NS": ("Set(Integer)", ["Set{-1, 0, 1}", "Set{1, 2}", "Set{-2}"])}
INTEGERS = [-3, -1, 0, 2]
# The attributes whose values the state comparison reads. A String is compared with each literal.
ATTRS = ["x", "y", "u", "b", "w"]
TLA_TYPES = {"I": "Integer", "B": "Boolean", "C": "C", "S": "Set(Integer)", "Q": "Sequence(Integer)",
             "T": "Tuple(p : Integer, q : Boolean)", "M": "Map(Integer, Integer)", "O": "Set(C)", "X": "String"}


class Grammar:
    """Random OCL expressions. The type letters: I Integer, B Boolean, C an object, S a set of Integer, Q a sequence,
    T a tuple, M a map, W a set of Boolean, O a set of C, SS a set of sets, X String, XS a set of String, BG a bag, QQ a
    collection of collections. d is the depth left, s the variables in scope as (name, type), the innermost last."""

    def __init__(self, seed):
        self.rnd = random.Random(seed)
        self.names = 0
        self.queries = False
        # True inside an invariant, where a line that USE or the plugin refuses costs one invariant and not the model.
        self.inv = False
        self.int_constant = "N"

    def pick(self, xs):
        return self.rnd.choice(xs)

    def var(self):
        if self.rnd.random() < .5:
            return self.pick([n for n in NAMES if n != self.int_constant])
        self.names += 1
        return "v" + str(self.names)

    @staticmethod
    def of(s, t):
        return [v for v, x in dict(s).items() if x == t]

    @staticmethod
    def free(s, name):
        """[name] when no variable in scope hides it."""
        return [] if name in dict(s) else [name]

    def gen(self, t, d, s):
        return getattr(self, t)(d, s)

    def defined(self, t, text, other):
        """text, or other when text is undefined. It keeps a random model out of the two known gaps of the plugin."""
        v, op = self.var(), "->" if t in ("S", "Q") else "."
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
            o = [str(rnd.randint(-2, 3)), "1"] + self.of(s, "I") * 2 + self.free(s, self.int_constant)
            for v in self.of(s, "C"):
                o += [v + a for a in (".x", ".y", ".u", ".u")]
            for v in self.of(s, "T"):
                o += [v + ".p"] * 2
            for v in self.of(s, "P"):
                o += [v + ".k", v + ".j", v + ".j"]
            return pick(o)
        a = lambda: self.I(d - 1, s)
        if rnd.random() < .06:
            o = [f"{self.pick([self.SS, self.XS, self.QQ])(d-1,s)}->size()"]
            if self.inv:
                o += [f"{self.O(d-1,s)}.{pick('xyu')}->asSet()->size()"]
                o += [f"{self.O(d-1,s)}->select({n})->size()" for n in ("b", "w", "main") if self.free(s, n)]
            return pick(o)
        if self.queries and rnd.random() < .03:
            # One element, so TLC compares no key: the key of the element must still be read.
            v = self.var()
            call = self.defined("I", self.query(s + [(v, "I")], v), "0")
            return f"Sequence{{{self.I(0,s)}}}->sortedBy({v} | {call})->size()"
        k = rnd.randrange(30)
        if k == 24:
            return pick([f"{self.S(d-1,s)}->product({self.S(0,s)})->size()", f"{self.S(0,s)}->functions({self.S(0,s)})->size()",
                         f"{self.SS(d-1,s)}->select(w{d} | not w{d}->isUndefined())->flatten()->size()"])
        if k == 25:
            v = self.var()
            key = self.defined("I", self.I(d - 1, s + [(v, "I")]), "0")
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
            o = ["true", "false"] + self.of(s, "B") * 2 + self.free(s, "BN")
            for v in self.of(s, "C"):
                o += [v + ".b", v + ".w", v + ".w"]
            for v in self.of(s, "T"):
                o += [v + ".q"]
            return pick(o)
        b, i = lambda: self.B(d - 1, s), lambda: self.I(d - 1, s)
        a = i
        if rnd.random() < .08:
            return self.kinds(d, s)
        if rnd.random() < .04:
            # A map with a key that can be undefined, and a value that a query precondition can refuse.
            key = lambda: f"{self.C(0,s)}.u" if rnd.random() < .6 else i()
            value = lambda: self.query(s, i()) if self.queries and rnd.random() < .7 else i()
            pairs = ", ".join(f"{key()} |-> {value()}" for _ in range(rnd.randint(1, 2)))
            return f"Map{{{pairs}}}.isUndefined()"
        k = rnd.randrange(39)
        if k > 36 and self.queries:
            # A query value that the body never reads: USE evaluates it, so a refused precondition makes it N/A.
            v, call = self.var(), f"{self.C(d-1,s)}.{pick(['qi','qj','qk'])}({a()})"
            return f"(let {v} : Integer = {call} in {b()})"
        if k < 5:
            return f"({i()} {pick(['<','<=','>','>='])} {i()})"
        if k < 9:
            t = pick(["I", "I", "B", "C", "S", "Q", "T", "M", "O", "X", "X"] + ["BG", "SS", "XS", "QQ"] * self.inv)
            u = t
            if self.inv and rnd.random() < .35:
                # USE compiles a comparison of two collections, or of two values that are not collections. An object of a
                # class with a one-letter name stays apart from other values, see Known gaps.
                collections = ["S", "Q", "BG", "SS", "O", "XS", "QQ"]
                u = pick(collections if t in collections else ["I", "X", "T", "M", "B"] if t != "C" else ["C"])
            return f"({self.gen(t,d-1,s)} {pick(['=','<>'])} {self.gen(u,d-1,s)})"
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

    def query(self, s, argument):
        return f"{self.pick(self.of(s,'C') or ['self'])}.{self.pick(['qi','qj','qk'])}({argument})"

    def kinds(self, d, s):
        """Membership and emptiness over collections of strings and of collections."""
        pick = self.pick
        forms = [f"{self.XS(d-1,s)}->{pick(['includes','excludes'])}({self.X(d-1,s)})",
                 f"{self.SS(d-1,s)}->includes({self.defined('S', self.S(d-1,s), 'Set{0}')})"]
        if self.inv:
            other = pick("SQ")
            forms += [f"{self.SS(d-1,s)}->includes({self.defined(other, self.gen(other,d-1,s), 'Sequence{0}' if other == 'Q' else 'Set{0}')})",
                      f"{self.QQ(d-1,s)}->{pick(['isEmpty','notEmpty'])}()"]
        return pick(forms)

    def XS(self, d, s):
        o = [f"Set{{{self.X(d-1,s)}, {self.X(0,s)}}}"] * 3 + ["Set{'a'}->select(z | false)"] * 2
        return self.pick(o)

    def QQ(self, d, s):
        """A collection of collections, of one kind in a body, of one or of two kinds in an invariant."""
        if not self.inv:
            return f"Set{{{self.Q(d-1,s)}, {self.Q(0,s)}}}"
        a = b = self.pick([self.S, self.Q, self.BG, self.M, self.T])
        if a in (self.S, self.Q, self.BG) and self.rnd.random() < .5:
            b = self.pick([self.S, self.Q, self.BG])
        return f"{self.pick(['Set', 'Sequence', 'Bag'])}{{{a(d-1,s)}, {b(0,s)}}}"

    def X(self, d, s):
        o = [self.pick([text for text, _ in STRINGS])] + self.of(s, "X") * 2 + [v + ".t" for v in self.of(s, "C")] * 3
        o += self.free(s, "TN")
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
                             + [v + ".s" for v in self.of(s, "C")] * 2 + self.free(s, "NS") + ["Set{1}->select(z | false)"])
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
            return self.pick([f"Sequence{{{self.I(min(d-1,1),s)}, {self.I(0,s)}}}", f"Sequence{{{self.I(0,s)}}}",
                              "Sequence{1}->select(z | false)"] + self.of(s, "Q"))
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
        return self.pick([f"Map{{{self.I(0,s)} |-> {self.I(d-1,s)}}}", f"Map{{1 |-> {self.I(0,s)}, 2 |-> {self.I(0,s)}}}",
                          f"Map{{{self.I(0,s)} |-> {self.I(d-1,s)}, {self.I(0,s)} |-> {self.I(0,s)}}}"] + self.of(s, "M"))

    def F(self, d, s):
        """A formula with oclIsEnabled()."""
        k = self.rnd.randrange(10)
        ps = self.of(s, "P") or ["P.allInstances()->any(z | z.k = 1)"]
        if d <= 0 or k < 2:
            return self.pick([self.pick(ps) + ".oclIsEnabled()"] * 2 + [self.B(min(d, 2), s)] * 2
                             + [f"({self.pick(ps)}.j > 0)", f"{self.pick(ps)}.g({self.pick(['1', '7'])})"])
        if k < 4:
            return f"(not {self.F(d-1,s)})"
        if k < 9:
            return f"({self.F(d-1,s)} {self.pick(['and','or','implies'])} {self.F(d-1,s)})"
        v = self.var()
        return f"P.allInstances()->{self.pick(['exists','forAll'])}({v} | {self.F(d-1,s+[(v,'P')])})"

    def body(self, n, s, d, names):
        """n statements. names: the object local, the Integer local, the Boolean local, and a local that nothing reads."""
        obj, num, flag, unread = names
        pick = self.pick
        out = []
        for _ in range(n):
            r = self.rnd.random()
            if self.queries and self.rnd.random() < .12:
                call = self.query(s, self.I(d - 1, s))
                out.append(pick([f"{unread} := {call}", f"{unread} := {call};\n    {unread} := 1;\n    self.x := {unread}"]))
            elif r < .2:
                out.append(f"{num} := {self.I(d,s)}")
            elif r < .3:
                out.append(f"{flag} := {self.B(d,s)}")
            elif r < .55:
                out.append(f"{pick(['self','self',obj])}.{pick('xyu')} := {self.I(d,s)}")
            elif r < .65:
                out.append(f"self.{pick('bw')} := {self.B(d,s)}")
            elif r < .73:
                out.append(f"self.s := {self.S(d,s)}")
            elif r < .8:
                out.append(f"{pick(['self',obj])}.t := {self.X(d,s)}")
            elif r < .9:
                out.append(f"{pick(['self',obj])}.o := {self.C(d,s)}")
            else:
                one = lambda: ";\n    ".join(self.body(1, s, d - 1, names))
                out.append(f"if {self.B(d,s)} then {one()} else {one()} end")
        return out


def parts(seed, invariants, depth, statements):
    """The random parts of the model of a seed. Shrinking removes entries from the lists."""
    g = Grammar(seed)
    g.int_constant = g.pick(["N", "N", "a"])
    constants = {g.int_constant: ("Integer", g.pick(INTEGERS))}
    constants.update({name: (kind, g.pick(values)) for name, (kind, values) in CONSTANTS.items()})
    free = [n for n in NAMES if n not in ("self", "C", "$e", g.int_constant)]
    names = g.rnd.sample([n for n in free if n != "p"], 5)
    obj, num, flag, unread, spare = names
    parameter = g.pick(free)
    sc = [("self", "C"), (obj, "C"), (num, "I"), (flag, "B")]
    qs = [("self", "C"), (parameter, "I")]
    pre_queries = g.rnd.random() < .5
    pre = lambda name: g.pick(["", "" if not pre_queries else
                               f"\n    pre {name}: {g.pick([parameter + ' > 0','self.x < 2',parameter + ' = self.u','not self.w','self.main'])}"])
    queries = [f"  {n}({parameter} : Integer) : {t} = {f(2,qs)}{pre('p' + n)}\n\n" for n, t, f in
               [("qi", "Integer", g.I), ("qj", "Integer", g.I), ("qk", "Integer", g.I), ("qb", "Boolean", g.B),
                ("qc", "Boolean", g.B)]]
    locals_ = (obj, num, flag, unread)
    # A body that calls a query with a precondition can fail in USE, and the spec must then stop.
    g.queries = g.rnd.random() < .5
    act = g.body(statements, sc, 2, locals_)
    g.queries = g.rnd.random() < .15
    setup = g.body(statements, sc, 2, locals_)
    g.queries = False
    apre = g.pick(["", "", "\n    pre more: " + g.B(2, [("self", "C")])])
    x0, x1 = g.rnd.randint(-1, 3), g.rnd.randint(0, 2)
    ipre = "" if g.rnd.random() >= .15 else "\n    pre init: " + g.B(2, [("self", "C")])
    reuse = seed % 2 == 1
    if reuse:
        # The second call must start with the declared variables undefined, as the first did.
        act = [f"self.y := {num}"] + act + [f"{num} := {g.I(2, sc)}"]
    if g.rnd.random() < .8:
        setup.insert(0, f"self.t := {g.pick([text for text, _ in STRINGS])}")
    if g.rnd.random() < .8:
        setup.insert(0, f"{obj}.t := {g.pick([text for text, _ in STRINGS])}")
    g.queries = True
    g.inv = True
    invs = []
    for k in range(invariants):
        if g.rnd.random() < .15:
            invs.append(f"context {g.pick(['p','p, r'])} : P inv I{k}: {g.F(3,[('p','P')])}")
            continue
        vs = g.pick([["a"], ["a", "b"], []])
        s = [(v, "C") for v in (vs or ["self"])]
        invs.append(f"context {', '.join(vs) + ' : ' if vs else ''}C inv I{k}: {g.B(depth,s)}")
    if seed % 10 == 0:
        # j has no value, so USE evaluates the right side of `and`, where g refuses 7. A spec that leaves it out says
        # TRUE. Every probe of it stops TLC, so only some seeds carry it.
        invs.append(f"context p : P inv I{invariants}: (((p.j > 0) and (p.g(7) or p.oclIsEnabled())) or true)")
    return {"queries": queries, "act": act, "setup": setup, "apre": apre, "ipre": ipre, "x": (x0, x1), "reuse": reuse,
            "invs": invs, "constants": constants, "locals": locals_, "spare": spare}


# The two parts of a tuple of the type Tuple(p : Integer, q : Integer). Each of null, an undefined Integer and 1 builds
# another type or content.
PARTS = ["null", "self.nil", "1"]


def equality_parts(seed):
    """A model whose invariants compare two values that have one declared type, or nearly one, and that expressions of two
    types built: empty collections of objects, integers and Booleans behind `OclAny`, and tuples whose parts are `null`.
    USE finds two such values unequal. For an odd seed the body compares two attributes and then gives them other values,
    so the types that decide the comparison are built after it."""
    rnd = random.Random(seed)
    pick = rnd.choice

    def condition():
        return pick(["self.main", "not self.main", "self.n > 0", "self.n > 1"])

    def built(k):
        """A collection of one built type, empty most of the time."""
        # No collection here holds an object, so that no comparison meets the gap of a class with a one-letter name.
        return pick([f"{k}{{self}}->select(z | false)", f"{k}{{self}}->reject(z | true)", f"{k}{{1}}->select(z | false)",
                     f"{k}{{1}}->select(z | z > 0)", f"{k}{{true}}->select(z | false)", f"oclEmpty({k}(Integer))"])

    def hidden(k):
        """The value of built(k) as an expression whose own type does not say what it holds."""
        b = built(k)
        forms = [b, f"(let w : {k}(OclAny) = {b} in w)", f"(if {condition()} then {b} else {built(k)} endif)",
                 f"(let w : {k}(OclAny) = {b} in w)->select(z | true)",
                 f"(let w : {k}(OclAny) = {b} in w)->reject(z | false)"]
        if k == "Set":
            forms += [f"(let w : {o}(OclAny) = {built(o)} in w)->asSet()" for o in ("Sequence", "Bag")]
            forms += [f"Set{{(let w : Set(OclAny) = {b} in w)}}->flatten()"]
        return pick(forms)

    def a_tuple():
        return f"Tuple{{p = {pick(PARTS)}, q = {pick(PARTS)}}}"

    def some_tuple():
        t = "Tuple(p : Integer, q : Integer)"
        return pick([a_tuple(), "self.tt", "self.tk", f"(if {condition()} then {a_tuple()} else {a_tuple()} endif)",
                     f"(let w : {t} = {a_tuple()} in w)"])

    def equality():
        k = pick(["Set", "Set", "Sequence", "Bag"])
        a, b = hidden(k), built(k)
        form = rnd.randrange(9)
        if form == 1:
            outer = pick(["Set", "Sequence"])
            a, b = f"{outer}{{{a}}}", f"{outer}{{{b}}}"
        elif form == 2:
            a, b = f"Tuple{{p = {a}}}", f"Tuple{{p = {b}}}"
        elif form == 3:
            a, b = f"{hidden('Set')}->product(Set{{1}})", f"{built('Set')}->product(Set{{1}})"
        elif form in (4, 5):
            a, b = pick(["self.tt", some_tuple()]), pick(["self.tk", some_tuple()])
        elif form == 6:
            a, b = f"Set{{{some_tuple()}}}", f"Set{{{some_tuple()}}}"
        elif form == 7:
            a, b = "self.tt", "self.tk"
        elif form == 8:
            # Two values whose types conform, which the plugin has to compare.
            a, b = pick([(f"(if {condition()} then Set{{1, 2}} else Set{{3}} endif)", "Set{2, 1}"),
                         ("Set{1}->select(z | z > 5)", "Set{self.x}->reject(z | z < 5)"),
                         ("Tuple{p = self.x, q = 1}", "Tuple{p = 1, q = 1}"), ("C.allInstances()", "Set{self, self.o}")])
        if rnd.random() < .5:
            a, b = b, a
        return f"{a} {pick(['=', '=', '=', '<>'])} {b}"

    obj, num, flag, unread, spare = "d", "num", "flag", "unread", "other"
    # One content and two built types, or one type.
    split = ["Tuple{p = null, q = self.nil}", "Tuple{p = self.nil, q = null}"]
    same = "Tuple{p = 1, q = 1}"
    later = seed % 2 == 1
    setup = []
    for target in ("self", obj):
        t, k = (same, same) if later else rnd.choice([split, split[::-1], [same, same], [split[0], split[0]]])
        setup += [f"{target}.tt := {t}", f"{target}.tk := {k}"]
    act = ["self.y := self.n"]
    if later:
        t, k = rnd.choice([split, split, split[::-1], [same, same], [split[0], split[0]]])
        # Only the types of the two attributes decide this comparison, and the statements after it build them.
        act = ["self.y := if self.tt = self.tk then 1 else 2 endif", f"self.tt := {t}", f"self.tk := {k}"]
    invs = [f"context C inv I{i}: {equality()}" for i in range(EQUALITY_INVARIANTS)]
    return {"queries": [], "act": act, "setup": setup, "apre": "", "ipre": "", "x": (1, 1), "reuse": True, "invs": invs,
            "constants": {"N": ("Integer", 1)}, "locals": (obj, num, flag, unread), "spare": spare,
            "attributes": "  tt : Tuple(p : Integer, q : Integer)\n  tk : Tuple(p : Integer, q : Integer)\n  nil : Integer\n"}


# The statements of an init model, over the objects d and e that the init operation may create. USE refuses a statement
# that inserts a link that exists or an undefined end, assigns an attribute of an undefined object, fails an assert or
# calls a query whose precondition is not true, and it then undoes the init operation.
INIT_STATEMENTS = ["d := new C", "e := new C", "d := self", "e := d", "e := self.o",
                   "insert (self, self) into Link", "insert (self, self) into Link", "insert (self, d) into Link",
                   "insert (self, d) into Link", "insert (d, self) into Link", "insert (e, self) into Link",
                   "insert (d, e) into Link", "insert (self.o, self) into Link", "insert (self, self.o) into Link",
                   "self.o := self", "self.o := d", "self.o := e", "self.x := self.x + 1", "d.x := self.x + 1",
                   "self.o.y := self.x", "e.y := 2", "assert self.x < 1", "assert self.y = 0", "self.y := self.g(self.x)",
                   "if self.x > 0 then insert (self, self) into Link else self.y := 1 end",
                   "if self.o.x > 0 then self.y := 5 else self.x := 2 end"]


def init_statements(seed):
    rnd = random.Random(seed)
    # Most models give d and e an object first, so that a later statement meets more than an undefined one.
    out = [f"{v} := {rnd.choice(values)}" for v, values in (("d", ["new C", "self"]), ("e", ["new C", "self", "d"]))
           if rnd.random() < .7]
    for _ in range(rnd.randint(1, 4)):
        inserts = [x for x in out if x.startswith("insert")]
        # A link that exists is the refusal that needs two statements, so an earlier insert comes again often.
        statement = rnd.choice(inserts) if inserts and rnd.random() < .4 else rnd.choice(INIT_STATEMENTS)
        # The pool holds c0 and two more objects. A full pool is a stop of the plugin's own.
        if "new C" not in statement or sum("new C" in x for x in out) < 2:
            out.append(statement)
    return out


def init_model(statements):
    body = "".join(f";\n    {x}" for x in statements)
    return f"""@tla(init="C::setup", invariants="every-state")
model M

@tla(objects="3")
class C
attributes
  x : Integer init: 0
  y : Integer init: 0
  done : Boolean init: false
  o : C
operations
  g(n : Integer) : Integer = n
    pre small: n < 2
  setup()
  begin
    declare d : C, e : C{body};
    self.done := true
  end
end

association Link between
  C[*] role lf
  C[*] role lg
end

constraints
context C inv T: true
"""


# The stops of TLC by which the spec refuses an init operation that USE refuses.
INIT_REFUSALS = r"Assert evaluated to FALSE; the second argument was: \"(C::setup: |C::g: precondition small failed)"
# USE names the objects that `new C` creates C1 and C2, and the pool of the spec gives them these values in that order.
POOL = {"c0": "C_1", "C1": "C_2", "C2": "C_3", "null": "Undef", "Undefined": "Undef"}


def judge_init(home, tlc_jar, folder, text):
    """Findings and counts: USE's state after the init operation against the initial state of the spec, or the two
    refusals of the init operation."""
    run = Run(home, tlc_jar, folder, text)
    run.commands = {"u": "!new C('c0')\n!c0.setup()\nc\n?c0.done\n?C.allInstances()->collect(z|Tuple{n = z, x = z.x, "
                         "y = z.y, o = z.o, done = z.done, l = z.lg})\n", "t": f"tla {folder}/out\n"}
    uo = run.use("u")
    to = run.use("t")
    counts = {"init": 1, "init_states": 0, "refused_by_use": 0}
    done = re.search(r"\?c0\.done\n-> (\w+) : ", uo)
    if not os.path.exists(os.path.join(folder, "out", "M.tla")):
        return [("NO SPEC", None, (uo + to)[-600:])], counts
    if not done:
        return [("UNREADABLE", None, uo[-600:])], counts
    probe = ("---- MODULE Probe ----\nEXTENDS M\nPNext == UNCHANGED vars\n"
             "Row == PrintT(<<\"S\", {<<s, C_x[s], C_y[s], C_o[s], C_done[s]>> : s \\in C}, Link>>)\n====\n")
    cfg = re.split(r"\n(?=(?:SPECIFICATION|INIT|INVARIANT))", run.read("out/M.cfg"))[0]
    run.write("out/Probe.tla", probe)
    run.write("out/Probe.cfg", cfg + "\nINIT Init\nNEXT PNext\nCHECK_DEADLOCK FALSE\nINVARIANT Row\n")
    out = run.tlc("Probe.tla", "Probe.cfg")
    printed = re.search(r'<<\s*"S",(.*)>>', out)
    if done.group(1) != "true":
        counts["refused_by_use"] = 1
        if printed:
            return [("SILENT", None, f"USE refuses the init operation, and the spec starts: {printed.group(1)[:200]}")], counts
        if not re.search(INIT_REFUSALS, reason(out)):
            return [("SILENT", None, f"USE refuses the init operation, and the spec does not say why: {reason(out)[:300]}")], counts
        return [], counts
    if "No error has been found" not in out or not printed:
        return [("STOPPED", None, "USE runs the init operation: " + (reason(out) or out[-400:]))], counts
    rows = re.findall(r"Tuple\{n=(\w+),x=(\w+),y=(\w+),o=(\w+),d=(\w+),l=Set\{([\w,]*)\}\}",
                      uo.replace("done=", "d="))
    value = lambda v: POOL.get(v, {"true": "TRUE", "false": "FALSE"}.get(v, v))
    use = ({(value(n), value(x), value(y), value(o), value(d)) for n, x, y, o, d, _ in rows},
           {(value(row[0]), value(end)) for row in rows for end in row[5].split(",") if end})
    tlc = (set(re.findall(r"<<(C_\d), (-?\w+), (-?\w+), (\w+), (TRUE|FALSE)>>", printed.group(1))),
           set(re.findall(r"<<(\w+), (\w+)>>", printed.group(1))))
    counts["init_states"] = 1
    if use != tlc:
        return [("STATE", None, f"USE reaches {[sorted(x) for x in use]}, TLC {[sorted(x) for x in tlc]}")], counts
    return [], counts


def shrink_init(home, tlc_jar, folder, statements, kind):
    """Leaves out statements while the same kind of finding stays."""
    i = len(statements) - 1
    while i >= 0:
        candidate = statements[:i] + statements[i + 1:]
        findings, _ = judge_init(home, tlc_jar, folder, init_model(candidate))
        if any(k == kind for k, _, _ in findings):
            statements = candidate
        i -= 1
    return statements


def given(p):
    """The command that sets the constants of the model."""
    return "constants " + ", ".join(f"{name} = {value}" for name, (_, value) in p["constants"].items()) + "\n"


def render(p):
    join = lambda stmts: "".join(f";\n    {x}" for x in stmts)
    x0, x1 = p["x"]
    obj, num, flag, unread = p["locals"]
    constants = "".join(f"constants {name} : {kind}\n" for name, (kind, _) in p["constants"].items())
    declare = f"declare {obj} : C, {num} : Integer, {flag} : Boolean, {unread} : Integer"
    tla, limit = ('calls="1 reuse"', 2) if p["reuse"] else ('step="call"', 1)
    return f'''@tla(init="C::setup", invariants="every-state")
model M

{constants}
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
{p.get("attributes", "")}operations
{"".join(p["queries"])}  setup()
  begin
    {declare}, {p["spare"]} : P;
    {p["spare"]} := new P; {p["spare"]}.k := 1; {p["spare"]} := new P;
    {obj} := new C;
    {obj}.x := {x0};
    self.main := true;
    self.x := {x1}{join(p["setup"])}
  end{p["ipre"]}

  @tla({tla})
  act()
  begin
    {declare};
    {obj} := self;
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
  g(n : Integer) : Boolean = n > 0
    pre pg: n < 3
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
    escaped = value.replace("\\", "\\\\").replace('"', '\\"').replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r")
    return '"' + escaped + '"'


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


def judge(home, tlc_jar, folder, p):
    """Findings as (kind, invariant index or None, detail), and the counts of the model of the parts p."""
    invariants, calls, constants = list(p["invs"]), 2 if p["reuse"] else 1, given(p)
    text = render(p)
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
    start = f"{constants}!new C('c0')\n!c0.setup()\nc\n"
    # A query that USE refuses stays on its call stack, and oclIsEnabled() is then N/A in every later check until a
    # `reset`. So each formula is checked again in a state that is built anew.
    formulas = [(st, inv_number(t)) for st in range(calls + 1) for t in invariants if re.match(r"context p[\w, ]* : P ", t)]
    again = "".join(f"reset\n{start}" + "!c0.act()\nc\n" * st + f"?'FORMULA {st} {k}'\ncheck P::I{k}\n" for st, k in formulas)
    run.commands = {"u": start + "?C.allInstances()->select(z|z.main)->size()\n" + observe + f"!c0.act()\nc\n{observe}" * calls
                    + again, "t": f"{constants}tla {folder}/out\n"}
    counts = {"compared": 0, "not_ok": 0, "stopped": 0, "stopped_ok": 0, "steps": 0, "kept": 0, "invariants": len(invariants),
              "init_refused": 0, "uncompiled": 0, "one_letter": 0}
    # An invariant that USE cannot compile, such as one whose variable hides a class, is left out of the model.
    head = text.count("\n") - len(invariants)
    uo = run.use("u")
    while "checking invariants" not in uo:
        lines = {int(a or b) - head - 1 for a, b in re.findall(r"^m\.use:(\d+):|/m\.use:(\d+):", uo, re.M)}
        new = sorted(k for k in lines if 0 <= k < len(invariants) and invariants[k])
        if not new:
            return [("NO SPEC", None, f"USE does not run the model: {uo[-600:]}")], counts
        counts["uncompiled"] += len(new)
        for k in new:
            invariants[k] = ""
        run.write("m.use", render(dict(p, invs=invariants)))
        uo = run.use("u")
    invariants = [t for t in invariants if t]
    counts["invariants"] = len(invariants)
    uo, *rechecked = re.split(r"-> 'FORMULA (\d+ \d+)' : String", uo)
    to = run.use("t")
    if not os.path.exists(os.path.join(folder, "out", "M.tla")):
        return [("NO SPEC", None, (uo + to)[-600:])], counts
    spec = run.read("out/M.tla")
    # A `calls` operation's next-state action takes a `N_` prefix when a variable has its name.
    quantified = re.search(r"^((?:\d+_)?C_act_next) ==", spec, re.M)
    next_action = quantified.group(1) if quantified else "C_act"
    have = [k for k in range(len(invariants)) if re.search(rf"^I{int(inv_number(invariants[k]))} ==", spec, re.M)]
    numbers = [inv_number(invariants[k]) for k in have]
    text_of = {inv_number(t): t for t in invariants}
    counts["kept"] = len(numbers)
    cfg = re.split(r"\n(?=(?:SPECIFICATION|INIT|INVARIANT))", run.read("out/M.cfg"))[0]
    values = ", ".join(tla.format("mm" if w == "true" else "dd") for _, tla, w in state)

    # The plugin can leave the operation out, with its refusal. The initial state is then the only one to compare.
    left_out = not re.search(rf"^{next_action} ==", spec, re.M)

    def probe(keys):
        p = "---- MODULE Probe ----\nEXTENDS M\n" + ("PStay == UNCHANGED vars\n" if left_out else "")
        p += f'PV == LET mm == {MAIN} dd == CHOOSE z \\in C : C_main[z] # TRUE IN PrintT(<<"ST", C_n[mm], {values}>>)\n'
        p += "".join(f'P{k} == PrintT(<<"GO", C_n[{MAIN}], {k}>>) /\\ PrintT(<<"INV", C_n[{MAIN}], {k}, I{k}>>)\n' for k in keys)
        run.write("out/Probe.tla", p + "====\n")
        run.write("out/Probe.cfg", cfg + f"\nINIT Init\nNEXT {'PStay' if left_out else next_action}\nCHECK_DEADLOCK FALSE\n"
                  "INVARIANT PV\n"
                  + "".join(f"INVARIANT P{k}\n" for k in keys))
        return run.tlc("Probe.tla", "Probe.cfg")

    truth, states, loud, live, findings = {}, {}, {}, list(numbers), []
    if re.search(r"->size\(\)\n-> 1 : Integer", uo) is None:
        # USE refuses the init operation, so the spec must stop in the initial state.
        out = probe([])
        if '<<"ST"' in out or not (expected_stop(reason(out)) or "C::setup: assertion 'precondition init' failed" in reason(out)):
            findings.append(("SILENT", None, f"USE refuses setup(), the spec does not stop on a precondition: {reason(out)}"))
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
    again = {tuple(map(int, key.split())): use_verdicts(part) for key, part in zip(rechecked[::2], rechecked[1::2])}
    for st, part in enumerate(re.split(r"checking invariants\.\.\.", uo)[1:]):
        if (step_error or left_out) and st > 0:
            break
        verdicts = use_verdicts(part)
        for (at, k), verdict in again.items():
            # An invariant that USE did not compile has no verdict to replace.
            if at == st and k in verdicts:
                verdicts[k] = verdict.get(k)
        if len(verdicts) != len(invariants) or None in verdicts.values():
            findings.append(("UNREADABLE", None, f"state {st}: {len(verdicts)} of {len(invariants)} verdicts of USE read"))
        for k, v in verdicts.items():
            key = (st, k)
            if key in loud:
                counts["stopped"] += 1
                counts["stopped_ok"] += v == "OK"
                if "<>" in text_of[k] and re.search(ONE_LETTER_STOP, loud[key]):
                    counts["one_letter"] += 1
                elif not expected_stop(loud[key]):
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
        if (step_error and st not in states) or (left_out and st > 0):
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
            findings, _ = judge(home, tlc_jar, folder, candidate)
        except subprocess.TimeoutExpired:
            return False
        return any(k == kind and (number is None or n == number) for k, n, _ in findings)

    best = dict(p, invs=[t for t in p["invs"] if number is None or inv_number(t) == number])
    if number is None:
        best["invs"] = ["context C inv I0: true"]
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
    if "No error has been found" not in out:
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
    equalities = list(range(EQUALITY_SEEDS[0], EQUALITY_SEEDS[1] + 1))
    processes, inits = [], []
    if not args.seeds:
        plan += [(seed, "equality", 0, 0) for seed in equalities]
        processes = list(range(PROCESS_SEEDS[0], PROCESS_SEEDS[1] + 1))
        inits = list(range(INIT_SEEDS[0], INIT_SEEDS[1] + 1))
    work = os.path.abspath(args.keep) if args.keep else tempfile.mkdtemp(prefix="undefined-")
    os.makedirs(work, exist_ok=True)
    home = scratch_home(os.path.abspath(args.use_home), os.path.abspath(args.plugin_jar), work)
    tlc_jar = os.path.abspath(args.tlc_jar)

    def one(item):
        seed, ni, d, bd = item
        p = equality_parts(seed) if ni == "equality" else parts(seed, ni, d, bd)
        folder = os.path.join(work, str(seed))
        try:
            findings, counts = judge(home, tlc_jar, folder, p)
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

    def one_init(seed):
        folder = os.path.join(work, str(seed))
        try:
            findings, counts = judge_init(home, tlc_jar, folder, init_model(init_statements(seed)))
        except subprocess.TimeoutExpired as e:
            findings, counts = [("TIMEOUT", None, str(e))], {}
        if not args.keep:
            shutil.rmtree(folder, ignore_errors=True)
        return seed, findings, counts

    try:
        with ThreadPoolExecutor(max_workers=args.jobs) as pool:
            results = list(pool.map(one, plan))
            process_results = list(pool.map(one_process, processes))
            init_results = list(pool.map(one_init, inits))
        total = {k: sum(c.get(k, 0) for item, _, _, c in results if item[1] != "equality") for k in
                 ("compared", "not_ok", "stopped", "stopped_ok", "steps", "kept", "invariants", "init_refused", "uncompiled",
                  "one_letter")}
        behaviour = {k: sum(c.get(k, 0) for *_, c in process_results) for k in ("process", "process_states", "removed")}
        setups = {k: sum(c.get(k, 0) for *_, c in init_results) for k in ("init", "init_states", "refused_by_use")}
        equality = {k: sum(c.get(k, 0) for item, _, _, c in results if item[1] == "equality")
                    for k in ("compared", "not_ok", "kept")}
        failing = [(item, p, f) for item, p, findings, _ in results for f in findings]
        init_failing = [(seed, f) for seed, findings, _ in init_results for f in findings]
        for item, _, (kind, number, detail) in failing[:20]:
            print(f"seed {item[0]} {kind}" + (f" I{number}" if number is not None else "") + f": {detail[:300]}")
        print(f"{sum(item[1] != 'equality' for item in plan)} seeds: {total['compared']} verdicts compared, {total['not_ok']} of them not OK in USE, "
              f"{total['kept']} of {total['invariants']} invariants in the spec, TLC stopped {total['stopped']} probes "
              f"({total['stopped_ok']} where USE says OK) and {total['steps']} steps, {total['init_refused']} models whose "
              f"init USE refuses, {total['uncompiled']} invariants that USE does not compile, {total['one_letter']} probes "
              "stopped on the known gap of a one-letter class name")
        process_failing = [(seed, f) for seed, findings, _ in process_results for f in findings]
        for seed, (kind, _, detail) in process_failing[:10]:
            print(f"seed {seed} {kind}: {detail[:300]}")
        print(f"{behaviour['process']} process models: {behaviour['process_states']} states compared, "
              f"{behaviour['removed']} with the process left out of the spec")
        print(f"{sum(item[1] == 'equality' for item in plan)} equality models: {equality['compared']} verdicts compared, "
              f"{equality['not_ok']} of them not OK in USE, {equality['kept']} invariants in the spec")
        for seed, (kind, _, detail) in init_failing[:10]:
            print(f"seed {seed} {kind}: {detail[:300]}")
        print(f"{setups['init']} init models: {setups['init_states']} initial states equal to USE's, "
              f"{setups['refused_by_use']} init operations that USE refuses")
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
        if init_failing:
            seed, (kind, _, detail) = min(init_failing, key=lambda x: (len(init_statements(x[0])), x[0]))
            small = shrink_init(home, tlc_jar, os.path.join(work, "smallest"), init_statements(seed), kind)
            print(f"smallest failing init model, seed {seed}, {kind}: {detail[:600]}")
            print(init_model(small))
        floor_ok = bool(args.seeds) or (total["compared"] >= FLOOR_COMPARED and total["not_ok"] >= FLOOR_NOT_OK
                                        and behaviour["process_states"] >= FLOOR_PROCESS_STATES
                                        and equality["compared"] >= FLOOR_EQUALITY_COMPARED
                                        and equality["not_ok"] >= FLOOR_EQUALITY_NOT_OK
                                        and setups["init_states"] >= FLOOR_INIT_STATES
                                        and setups["refused_by_use"] >= FLOOR_INIT_REFUSED)
        if not floor_ok:
            print(f"FAIL below the floor of {FLOOR_COMPARED} verdicts compared, {FLOOR_NOT_OK} not OK in USE, "
                  f"{FLOOR_PROCESS_STATES} process states, {FLOOR_EQUALITY_COMPARED} verdicts of the equality models with "
                  f"{FLOOR_EQUALITY_NOT_OK} not OK, {FLOOR_INIT_STATES} initial states and {FLOOR_INIT_REFUSED} init "
                  "operations that USE refuses")
        if failing or process_failing or init_failing or not floor_ok:
            print(f"FAIL {len(failing) + len(process_failing) + len(init_failing)} findings")
            return 1
        print(f"PASS {total['compared']} verdicts equal")
        return 0
    finally:
        shutil.rmtree(home, ignore_errors=True)
        if not args.keep:
            shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
