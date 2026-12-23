#!/usr/bin/env python3
"""Random judge for processes that call operations: USE's `step` search against the plugin's `tla -check`.

judge.py <USE home> <tla2tools.jar> <work dir> <first seed> <count> [--profile base|body] [-v]
judge.py <USE home> <tla2tools.jar> <work dir> --reduce <seed> [--profile base|body]
"""
import copy
import json
import os
import queue
import random
import re
import shutil
import subprocess
import sys
import threading
import time

MAX_STATES = 250
CLASSES = ("SILENT", "ALARM", "LOUD", "STATES")
# Share of the models that hold one process-body statement that USE can refuse.
FAULT_RATE = {"base": 0.0, "full": 0.25, "body": 0.75}
AWAIT_RATE, ENABLED_RATE = 0.65, 0.6
FAULT_KINDS = ("undef", "dup", "end")  # assignment through an undefined object, link exists, link end undefined


class Skip(Exception):
    pass


# ------------------------------------------------------------------ generator

def gen(seed, profile):
    """A model as data, so that --reduce can delete parts. render() turns it into USE text."""
    r = random.Random(seed)
    full = profile == "full"
    body = profile == "body"
    risky = lambda p=0.08: r.random() < p
    nproc = r.choice((1, 2, 2, 2))
    twocls = nproc == 2 and r.random() < 0.3
    procs = [{"name": "p1", "cls": "W", "linked": r.random() < 0.85}]
    if nproc == 2:
        procs.append({"name": "p2", "cls": "V" if twocls else "W", "linked": not twocls and r.random() < 0.6})
    m = {"seed": seed, "profile": profile, "deadlock": r.random() < 0.3, "procs": procs, "ops": {}, "invs": [],
         "items_in": r.choice((1, 2, 2)), "classes": {}}

    def op(name, cls, sig, body, pre, post, decl=""):
        m["ops"][f"{cls}::{name}"] = {"cls": cls, "sig": sig, "decl": decl, "body": body, "pre": pre, "post": post}

    def some(good, bad, cap=2, p_bad=0.05):
        out = r.sample(good, r.randint(0, min(cap, len(good))))
        if bad and risky(p_bad):
            out.append(r.choice(bad))
        return out

    used = set()

    def cls_body(cls):
        def guard(with_item=False):
            gs = ["self.h.n < 2", "self.h.n <> 1", "self.d < 2", "self.h.n >= 0"]
            if full:
                gs += ["self.h.m <> Mode::busy", "self.h.canAdd(1)", "self.h.rec->size() < 2",
                       "self.m.isUndefined()", "self.h.last.isUndefined()", "self.h.items->notEmpty()",
                       "self.h.m = Mode::off or self.h.n < 2", "self.h.m <> Light::off"]
                if with_item:
                    gs += ["self.h.rec->excludes(i)", "self.h.items->includes(i)", "i.k < 1", "i.l = Light::off",
                           "self.h.m <> i.l",
                           "self.h.rec->excludes(i)", "self.h.canTake(i)"]
            elif with_item:
                gs += ["i <> self.d", "self.h.n < i"]
            return r.choice(gs)

        def action(item):
            if body and r.random() < 0.5:
                moves = ["self.it := self.h.a", "self.it := null", "self.h.last := self.it",
                         "self.h.last := self.h.a", "self.it := self.h.last"]
                if item:
                    moves += ["self.h.last := self.h.a", "self.d := i"]
                return [r.choice(moves)]
            if not full:
                pool = [["self.h.n := (self.h.n + 1).mod(3)"], ["self.h.f := not self.h.f"],
                        ["t := self.h.n", "self.d := (t + 1).mod(3)", "t := null"],
                        ["if self.h.f then self.h.n := (self.h.n + 2).mod(3) else self.d := 0 end"]]
                if item:
                    pool += [["self.d := i"], ["self.h.n := (self.h.n + i).mod(3)"]]
                return list(r.choice(pool))
            rcv = r.choice(("self.h", "self.h", "self.h", "self.hub" if all(p["linked"] for p in procs) else "self.h"))
            val = r.choice(("Mode::on", "Mode::off", "Mode::busy", "self.m", "self.h.m"))
            pool = [("add", [f"{rcv}.add({r.choice((1, 1, 2))}, {val})"]),
                    ("add", ["t := 1", f"{rcv}.add(t, {val})", "self.d := t", "t := null"]),
                    ("outer", ["t := 2", f"{rcv}.outer(1)", "self.d := t.mod(3)", "t := null"]),
                    ("bump", [f"self.bump({r.choice((1, 1, 2))})"]),
                    ("bump", ["t := self.d", "self.bump(1)", "self.d := (self.d + t).mod(3)", "t := null"]),
                    ("note", [f"{rcv}.note(self.h.last)"]),
                    ("note", [f"{rcv}.note({r.choice(('self.it', 'self.h.last', 'null'))})"]),
                    ("touch", [f"{rcv}.touch(self.h.last)"] if risky(0.3) else [f"{rcv}.add(1, {val})", f"self.bump(1)"]),
                    ("flip", [f"{rcv}.flip()"]),
                    ("add", [f"if self.h.n < 2 then {rcv}.add(1, {val}) end"]),
                    ("bump", ["if self.d < 1 then self.bump(1) else self.d := 0 end"]),
                    ("make", [f"{rcv}.make()"]),
                    ("make", [f"{rcv}.make()", "self.it := self.h.last"])]
            if item:
                pool += [("mark", [f"{rcv}.mark(i)"]), ("mark", [f"{rcv}.mark(i)"]),
                         ("touch", [f"{rcv}.touch(i)"]), ("note", [f"{rcv}.note(i)", "self.it := i"]),
                         ("mark", [f"{rcv}.touch(i)", f"{rcv}.mark(i)"]),
                         ("take", [f"{rcv}.take(i)"])]
            _, stmts = r.choice(pool)
            used.update(re.findall(r"\.(\w+)\(", " ".join(stmts)))
            return list(stmts)

        def branch(awaits=True):
            item = r.random() < 0.4
            rng = None
            if item:
                rng = r.choice(("self.h.items", "self.h.items", "self.h.rec", "self.h.items - self.h.rec",
                                "self.hub.items" if all(p["linked"] for p in procs) else "self.h.items")) \
                    if full else "Set{1, 2}"
            g = guard(item) if awaits and r.random() < 0.85 else None
            return {"with": rng, "guard": g, "stmts": action(item)}

        shape = r.choice(("loop", "loop", "seq", "seq", "count"))
        low = cls.lower()
        if shape == "loop":
            return [{"label": "A" + low, "kind": "loop", "branches": [branch() for _ in range(r.randint(2, 4))]}]
        if shape == "count":
            b = branch()
            return [{"label": "L" + low, "kind": "count", "branches": [b]},
                    {"label": "M" + low, "kind": "seq", "branches": [branch()]}]
        return [{"label": f"S{i}{low}", "kind": "seq",
                 "branches": [branch() for _ in range(r.choice((1, 1, 2)))]} for i in range(r.randint(2, 3))]

    for cls in sorted({p["cls"] for p in procs}):
        m["classes"][cls] = cls_body(cls)

    if full:
        addq = "(self.n + x).mod(3)"
        op("add", "Hub", "add(x : Integer, v : Mode)", ["t := self.n + x", "self.n := t.mod(3)", "self.m := v"],
           some([("positive", "x > 0"), ("small", "x < 3"), ("defined", "self.n.isDefined()"),
                 ("can", "self.canAdd(0)")],
                [("low", "self.n + x < 3"), ("given", "v.isDefined()"), ("quiet", "v <> Mode::busy"),
                 ("enough", "self.items->size() >= x")]),
           some([("added", f"self.n = {addq}".replace("self.n + x", "self.n@pre + x")), ("moded", "self.m = v"),
                 ("letsum", "let s : Integer = self.n@pre + x in self.n = s.mod(3)"),
                 ("same", "self.rec = self.rec@pre"),
                 ("still", "Item.allInstances()->forAll(j | j.k = j.k@pre)")],
                [("grew", "self.n > self.n@pre"), ("changed", "self.m <> self.m@pre"),
                 ("others", "W.allInstances()->forAll(w | w.d = self.n@pre)")]),
           decl="declare t : Integer;")
        op("outer", "Hub", "outer(x : Integer)", ["t := x", "self.add(t, Mode::on)", "self.flip()"],
           some([("unit", "x = 1")], [("outlow", "self.n < 2")]),
           some([("outadded", "self.n = (self.n@pre + x).mod(3)"), ("flipped", "self.f <> self.f@pre")],
                [("outsame", "self.m = self.m@pre")]),
           decl="declare t : Integer;")
        op("flip", "Hub", "flip()", ["self.f := not self.f"], [],
           some([("toggled", "self.f = not self.f@pre"), ("kept", "self.n = self.n@pre")],
                [("up", "self.f")]))
        guarded = not risky(0.06)
        op("mark", "Hub", "mark(i : Item)",
           ["if self.rec->excludes(i) then insert (self, i) into Rec end" if guarded else "insert (self, i) into Rec"],
           some([("some", "i.isDefined()"), ("mine", "self.items->includes(i)")],
                [("fresh", "self.rec->excludes(i)")]),
           some([("recorded", "self.rec = self.rec@pre->including(i)"), ("has", "self.rec->includes(i)"),
                 ("owned", "i.recorder = self"),
                 ("letrec", "let s : Set(Item) = self.rec@pre->including(i) in self.rec->includesAll(s)")],
                [("one", "self.rec->size() <= 1"), ("wasnew", "self.rec@pre->excludes(i)"),
                 ("before", "i.recorder@pre = self")]))
        op("touch", "Hub", "touch(i : Item)",
           ["t := i.k", "i.k := (t + 1).mod(2)", "i.m := self.m", "self.last := i"],
           some([("some", "i.isDefined()")], [("zero", "i.k = 0"), ("off", "i.l = Light::off and i.k = 0")]),
           some([("bumped", "i.k = (i.k@pre + 1).mod(2)"), ("lasted", "self.last = i"), ("moded", "i.m = self.m"),
                 ("onemoved", "let moved : Set(Item) = Item.allInstances()->select(j | j.k <> j.k@pre) in "
                              "moved->size() <= 1 and moved->forAll(j | j = i)")],
                [("waslast", "self.last = self.last@pre"), ("rose", "i.k > i.k@pre")]),
           decl="declare t : Integer;")
        op("note", "Hub", "note(i : Item)", ["self.last := i"],
           some([], [("some", "i.isDefined()"), ("notlast", "self.last <> i")], p_bad=0.15),
           some([("noted", "self.last = i"), ("untouched", "Item.allInstances()->forAll(j | j.k = j.k@pre)")],
                [("waslast", "self.last = self.last@pre")]))
        op("take", "Hub", "take(i : Item)",
           ["if self.canTake(i) then i.l := Light::red end", "self.mark(i)"],
           some([("some", "i.isDefined()")], [("can", "self.canTake(i)")]),
           some([("took", "self.rec->includes(i)"), ("red", "i.l <> Light::off or i.l@pre = Light::off")],
                [("wasoff", "i.l = i.l@pre")]))
        adopt = ["insert (self, j) into Has"] if r.random() < 0.3 else []
        op("make", "Hub", "make()",
           ["if Item.allInstances()->size() < 3 then j := new Item; j.k := 0; j.l := Light::off; "
            + "".join(x + "; " for x in adopt) + "self.last := j end"],
           [],
           some([("bounded", "Item.allInstances()->size() <= 3"), ("lasted", "Item.allInstances()->size() > 2"),
                 ("oldkept", "Item.allInstances()->size() >= Item.allInstances@pre()->size()"),
                 ("apart", "self.m <> Light::off")],
                [("same", "Item.allInstances()->size() = Item.allInstances@pre()->size()"),
                 ("mixed", "self.m = Light::off")]),
           decl="declare j : Item;")
        for cls in m["classes"]:
            op("bump", cls, "bump(x : Integer)", ["t := self.d", "self.d := (t + x).mod(3)"],
               some([("positive", "x > 0")], [("room", "self.d + x < 3"), ("one", "x = 1")]),
               some([("moved", "self.d = (self.d@pre + x).mod(3)"), ("hubkept", "self.h.n = self.h.n@pre"),
                     ("othersd", f"{cls}.allInstances()->select(w | w.d <> w.d@pre)->size() <= 1")],
                    [("up", "self.d > self.d@pre")]),
               decl="declare t : Integer;")
        keep = set(used)
        if "outer" in keep:
            keep.update(("add", "flip"))
        if "take" in keep:
            keep.add("mark")
        calls = {cls: str(steps) for cls, steps in m["classes"].items()}
        m["ops"] = {k: v for k, v in m["ops"].items() if k.split("::")[1] in keep  # an uncalled operation is a
                    and (k.split("::")[1] != "bump" or "self.bump(" in calls[v["cls"]])}  # settings step

    w = sorted(m["classes"])[0]
    good = [("Hub", "Range", "self.n >= 0 and self.n < 3"),
            (w, "Dom", "self.d >= 0 and self.d < 3"),
            (w, "En", "self.oclIsEnabled() or self.d >= 0")]
    bad = [("Hub", "Low", "self.n < 2"), (w, "Low2", "self.d < 2"), (w, "Live", "self.oclIsEnabled()"),
           ("Hub", "AnyLive", f"{w}.allInstances()->exists(w | w.oclIsEnabled()) or self.n = 0")]
    if full:
        good += [("Hub", "Sub", "self.items->includesAll(self.rec)"),
                 ("Hub", "Some", "self.n.isDefined()"),
                 ("Hub", "Typed", "self.m.isUndefined() or self.m.isDefined()"),
                 (f"a, b : {w}", "Pair", "a <> b implies a.d + b.d < 6"),
                 (f"h : Hub", "NavSelf", "h.workers->forAll(w | w.oclIsEnabled() or w.d >= 0)"),
                 ("Hub", "Apart", "self.m <> Light::off"),
                 ("Hub", "TwoOffs", "Set{self.m, Light::off}->size() = 2"),
                 ("h : Hub", "Pool", "Item.allInstances()->size() <= 3")]
        bad += [("Hub", "NavLive", "self.workers->exists(w | w.oclIsEnabled())"),
                ("h : Hub", "NavAll", "h.workers->forAll(w | w.oclIsEnabled())"),
                ("h : Hub", "Dead", "h.workers->exists(w | w.oclIsEnabled()) or h.rec->notEmpty()"),
                (f"a, b : {w}", "Excl", "a <> b implies not (a.d = 1 and b.d = 1)"),
                (f"w : {w}", "Named", "w.oclIsEnabled() or w.d = 0"),
                (f"h : Hub", "Calm", "h.m <> Mode::busy"),
                ("h : Hub", "Few", "h.rec->size() < 2"),
                ("Hub", "Mixed", "self.m = Light::off or self.n = 0"),
                ("Hub", "Small", "Item.allInstances()->size() < 3")]
    m["invs"] = r.sample(good, r.randint(1, 3))
    if r.random() < 0.45:
        m["invs"] += r.sample(bad, r.choice((1, 1, 2)))
    if profile == "base":  # everything below draws from its own stream, and none of it runs in `base`
        return m
    add_procedures(m, random.Random(f"proc-{seed}"))
    ra = random.Random(f"await-{seed}")
    awaits = ra.random() < AWAIT_RATE
    alone = awaits and ra.random() < 0.6  # no planted statement: the await is the only new way to be refused
    rf = random.Random(f"fault-{seed}")
    if rf.random() < FAULT_RATE[profile] and not alone:
        plant_fault(m, rf)
    if awaits:
        add_awaits(m, ra)
    re_ = random.Random(f"enabled-{seed}")
    if re_.random() < ENABLED_RATE:
        add_enabled_invariants(m, re_)
    return m


# ------------------------------------------------------------------ await, preconditions, oclIsEnabled

def condition(m, r, owner, item):
    """A condition that can be undefined, or be false because `=` reads an undefined value. `owner` is the class
    of `self`, "Hub" or a process class. `item` says that `i` is an Item in scope."""
    full = m["profile"] == "full"
    if owner == "Hub":
        pool = ["self.last.k < 1", "self.last.k >= 0", "self.last.k = 0", "self.last.k <> 1",
                "self.n.mod(self.n) < 2", "self.n.mod(self.n) = 0", "(self.n div self.n) > 0"]
        if full:
            pool += ["self.last.l = Light::off", "self.last.recorder.n >= 0", "self.last.recorder = self",
                     "self.last.m = Mode::off"]
        terms, guard = ["self.f", "self.n < 2", "self.n = 0"], "self.last.isDefined()"
    else:
        pool = ["self.it.k > 0", "self.it.k >= 0", "self.it.k < 1", "self.h.last.k < 1", "self.h.last.k >= 0",
                "self.it.k = 0", "self.h.last.k = 0", "self.h.last.k <> 1", "self.h.n.mod(self.d) < 2",
                "self.h.n.mod(self.d) = 0", "(self.d div self.h.n) >= 0"]
        if full:
            pool += ["self.hub.n < 3", "self.hub.n = 0", "self.it.l = Light::off", "self.h.last.l = Light::off",
                     "self.it.recorder.n >= 0", "self.h.last.recorder = self.h", "self.it.m = Mode::off",
                     "self.h.last.m <> Mode::busy", "self.h.rec->includes(self.it)"]
        if item:
            pool += (["i.recorder.n < 3", "i.recorder.n >= 0", "i.recorder.n = 0", "i.recorder = self.h",
                      "i.m = Mode::off"] if full else ["i.k <= self.it.k", "i.k = self.it.k", "i.k < self.h.last.k"]) * 3
        terms, guard = ["self.h.f", "self.h.n < 2", "self.d = 0", "self.h.n = 0"], "self.it.isDefined()"
    a = r.choice(pool)
    if r.random() < 0.6:
        return a
    form = r.choice(("not ({a})", "({a}) or {t}", "{t} or ({a})", "({a}) and {t}", "{t} and ({a})",
                     "({a}) implies {t}", "{t} implies ({a})", "{g} and ({a})"))
    return form.format(a=a, t=r.choice(terms), g=guard)


def preconditions(m, r, owner, tag):
    """One or two preconditions of a procedure, each can be false or undefined in a reachable state."""
    full = m["profile"] == "full"
    if owner == "Hub":
        pool = ["self.n < 2", "self.f", "not self.f", "self.n <> 1", "x > 1", "x.mod(self.n) = 0"]
        if full:
            pool += ["self.m <> Mode::busy", "self.m = Mode::off"]
    else:
        pool = ["self.d < 2", "self.d <> 1", "self.h.n < 2", "self.h.f", "x > 1"]
    exprs = []
    for _ in range(r.choice((1, 1, 2))):
        e = r.choice(pool) if r.random() < 0.55 else condition(m, r, owner, False)
        if e not in exprs:
            exprs.append(e)
    return [(f"q{tag}{j}", e) for j, e in enumerate(exprs)]


def add_awaits(m, r):
    """One or two `await` statements with a condition() at the top of a step, after a statement, in `either`,
    in `with`, in `if`, or in a procedure."""
    full = m["profile"] == "full"
    over = lambda: r.choice(("self.h.items", "Item.allInstances()", "self.h.rec") if full
                            else ("Item.allInstances()", "self.h.rec"))
    has_item = lambda b: b["with"] not in (None, "Set{1, 2}")
    for _ in range(r.choice((1, 1, 1, 2))):
        cls = r.choice(sorted(m["classes"]))
        steps = m["classes"][cls]
        plain = [s for s in steps if s["kind"] != "count"]  # in a counted loop a guard is an `if`
        at = r.choice(("top",) * 4 + ("either",) * 3 + ("with",) * 3 + ("after", "if") + ("proc",) * 4)
        procs = [(k, o) for k, o in m["ops"].items() if "steps" in o]
        if at == "proc" and not procs:
            at = "top"
        if at == "either" and not [s for s in plain if not any(b.get("proc") for b in s["branches"])]:
            at = "top"
        if at == "with" and not [b for s in plain for b in s["branches"]
                                 if not b.get("proc") and b["with"] != "Set{1, 2}"]:
            at = "top"
        if at == "proc":
            key, o = r.choice(procs)
            step = r.choice(o["steps"])
            name = o["sig"].split("(")[0]
            cls = next((c for c, ss in m["classes"].items() for s in ss for b in s["branches"]
                        if f".{name}(" in b.get("proc", "")), cls)
            text = "await " + condition(m, r, "Hub" if o["cls"] == "Hub" else cls, False)
            if step["stmts"][0].startswith("await "):
                step["stmts"][0] = text
            elif r.random() < 0.85:
                step["stmts"].insert(0, text)
            else:
                step["stmts"].insert(1, text)
                at = "proc-after"
        elif at == "either":
            st = r.choice([s for s in plain if not any(b.get("proc") for b in s["branches"])])
            item = r.random() < 0.4
            cond = condition(m, r, cls, item)
            st["branches"].append({"with": over() if item else None, "guard": cond, "stmts": []})
            text = "await " + cond
        elif at in ("with", "top"):
            br = r.choice([b for s in plain for b in s["branches"]
                           if at == "top" or (not b.get("proc") and b["with"] != "Set{1, 2}")])
            if at == "with":
                br["with"] = br["with"] or over()
            br["guard"] = condition(m, r, cls, has_item(br))
            text = "await " + br["guard"]
        else:
            br = r.choice([b for s in steps for b in s["branches"]])
            text = "await " + condition(m, r, cls, has_item(br))
            if at == "if":
                text = f"if {r.choice(('self.d = 0', 'self.d < 2', 'self.h.f'))} then {text} end"
            elif not br["stmts"]:
                br["stmts"].append("self.d := self.d")
            br["stmts"].append(text)
        m.setdefault("awaits", []).append({"at": at, "cls": cls, "stmt": text})


def add_enabled_invariants(m, r):
    """Invariants that read oclIsEnabled() of a process, alone or mixed with terms, mostly on a class that holds a
    statement that USE can refuse."""
    full = m["profile"] == "full"
    hazard = sorted({a["cls"] for a in m.get("awaits", [])}
                    | {c for c, ss in m["classes"].items() for s in ss for b in s["branches"]
                       if b.get("fault") or b.get("proc")}) or sorted(m["classes"])
    of = lambda v: [f"{v}.d = 0", f"{v}.d < 2", f"{v}.d >= 0", f"{v}.h.n = 0", f"{v}.h.f", f"{v}.it.isDefined()",
                    f"{v}.it.k = 0", "false", "true"]
    of_hub = ["self.n = 0", "self.f", "self.n < 2", "self.n >= 0", "false", "true"]
    forms = (["{e}", "not ({e})", "({e}) and {t}", "{t} and ({e})", "not (({e}) and {t})", "not ({e}) or {t}",
              "not (({e}) or not ({t}))"] + ["({e}) or {t}", "{t} or ({e})", "{t} implies ({e})",
                                             "({e}) implies {t}"] * 2)
    for n in range(r.choice((1, 1, 2))):
        cls = r.choice(hazard)
        shape = r.choice(("self", "self", "self", "named", "exists", "forall", "pair") + (("nav",) if full else ()))
        if shape == "self":
            ctx, e, terms = cls, "self.oclIsEnabled()", of("self")
        elif shape == "named":
            ctx, e, terms = f"v : {cls}", "v.oclIsEnabled()", of("v")
        elif shape == "pair":
            ctx, terms = f"a, b : {cls}", of("a")
            e = "a <> b implies (a.oclIsEnabled() or b.oclIsEnabled())"
        elif shape == "nav":
            role = "workers" if cls == "W" else "others"
            ctx, terms = "h : Hub", [t.replace("self.", "h.") for t in of_hub]
            e = f"h.{role}->{r.choice(('forAll', 'exists'))}(x | x.oclIsEnabled())"
        else:
            ctx, terms = "Hub", of_hub
            e = f"{cls}.allInstances()->{'forAll' if shape == 'forall' else 'exists'}(x | x.oclIsEnabled())"
        m["invs"].append((ctx, f"En{n}", r.choice(forms).format(e=e, t=r.choice(terms))))


def add_procedures(m, r):
    """Operations with labels. One operation per call site, with a literal argument, so that the label that `step`
    lists says where the process is, where it returns and what the parameter is. No local lives across a label.
    USE fails such a call inside `either` or `with`, so it ends a step that has neither."""
    if r.random() >= 0.7:
        return
    for cls, steps in m["classes"].items():  # an endless loop has no call site, so a first step makes one
        if steps[0]["kind"] == "loop" and r.random() < 0.5:
            steps.insert(0, {"label": "Z" + cls.lower(), "kind": "seq",
                             "branches": [{"with": None, "guard": None, "stmts": []}]})
    sites = []
    for cls, steps in m["classes"].items():
        for st in steps:
            if st["kind"] != "loop" and len(st["branches"]) == 1 and not st["branches"][0]["with"]:
                sites.append((cls, st["branches"][0]))
    r.shuffle(sites)
    for n, (cls, br) in enumerate(sites[:r.choice((1, 1, 2))]):
        tag = f"{cls}{n}"
        shape = r.choice(("hub", "hub", "await", "nested"))
        has_pre = r.random() < 0.7
        pre = preconditions(m, r, cls if shape == "nested" else "Hub", tag) if has_pre else []
        x = r.choice((1, 2))
        if shape == "nested":  # a procedure of the process class that calls a plain operation inside a step
            key, name, rcv = f"{cls}::q{tag}", f"q{tag}", "self"
            steps_ = [(f"Qa{tag}", ["self.d := (self.d + x).mod(3)"]), (f"Qb{tag}", ["self.h.flip()"])]
            owner = cls
        else:
            key, name, rcv = f"Hub::p{tag}", f"p{tag}", "self.h"
            first = ["self.n := (self.n + x).mod(3)"]
            if shape == "await":
                first.insert(0, "await self.f or self.n < 2")
            steps_ = [(f"Pa{tag}", first), (f"Pb{tag}", ["self.f := not self.f"])]
            owner = "Hub"
        m["ops"][key] = {"cls": owner, "sig": f"{name}(x : Integer)", "decl": "", "body": [], "pre": pre, "post": [],
                         "steps": [{"label": l, "stmts": s} for l, s in steps_]}
        if shape == "nested" and "Hub::flip" not in m["ops"]:
            m["ops"]["Hub::flip"] = {"cls": "Hub", "sig": "flip()", "decl": "", "body": ["self.f := not self.f"],
                                     "pre": [], "post": []}
        call = f"{rcv}.{name}({x})"
        br["proc"] = f"if self.h.n < 2 then {call} end" if r.random() < 0.25 else call


def fault_statement(m, r, kind, cls, item):
    """A statement of the given kind for a step of `cls`. `item` says that `i` is in scope."""
    linked = all(p["linked"] for p in m["procs"] if p["cls"] == cls)
    if kind == "undef":
        pool = ["self.it.k := 1", "self.it.k := 1", "self.h.last.k := 1"]
        if m["profile"] == "full":
            pool += ["self.h.last.l := Light::red"] + ([] if linked else ["self.hub.n := 0"])
            if item:
                pool += ["i.recorder.n := 0", "i.recorder.n := 0"]
    elif kind == "dup":
        pool = ["insert (self.h, self.h.last) into Rec"]
        if m["profile"] == "full":
            pool += [f"insert (self, self.h) into Uses{cls}", "insert (self.h, self.it) into Has"]
        else:
            pool += ["insert (self.h, self.h.a) into Rec"]
        if item:
            pool += ["insert (self.h, i) into Rec"] * 3
            if m["profile"] == "full":
                pool += ["insert (self.h, i) into Has"] * 2
    else:
        pool = ["insert (self.h, self.it) into Rec", "insert (self.h, self.h.last) into Rec"]
        if m["profile"] == "full":
            pool += ["insert (self.h, self.h.last) into Has"]
            if item and not linked:
                pool += ["insert (self.hub, i) into Rec"]
    return r.choice(pool)


def plant_fault(m, r):
    """One statement that USE can refuse, in one step of one process body (or of a procedure it calls)."""
    full = m["profile"] == "full"
    kind = r.choice(FAULT_KINDS)
    cls = r.choice(sorted(m["classes"]))
    steps = m["classes"][cls]
    branches = [b for st in steps for b in st["branches"]]
    places = ["top", "after", "either", "if", "with"] + (["aftercall", "aftercall"] if full else [])
    procs = [o for o in m["ops"].values() if "steps" in o]
    if procs:
        places += ["proc"] * 4
    at = r.choice(places)
    br = r.choice(branches)
    over = "Item.allInstances()" if not full else r.choice(("self.h.items", "Item.allInstances()", "self.h.rec"))
    if at == "proc":
        o = r.choice(procs)
        step = r.choice(o["steps"])
        owner = "self.h" if o["cls"] == "Hub" else "self"
        stmt = "self.last.k := 1" if owner == "self.h" else "self.it.k := 1"
        kind = r.choice(FAULT_KINDS)
        if kind != "undef":
            h = "self" if owner == "self.h" else "self.h"
            stmt = f"insert ({h}, {h}.last) into Rec"
        if r.random() < 0.5:
            step["stmts"].append(stmt)
        else:
            step["stmts"].insert(1 if step["stmts"][0].startswith("await ") else 0, stmt)
        m["fault"] = {"at": at, "kind": kind, "stmt": stmt}
        return
    if at == "either":
        usable = [st for st in steps if not any(b.get("proc") for b in st["branches"])]
        if not usable:
            at = "top"
        else:
            st = r.choice(usable)
            item = r.random() < 0.4
            br = {"with": over if item else None, "guard": None, "stmts": []}
            if st["kind"] == "count" and len(st["branches"]) == 1:
                br["guard"] = None
            st["branches"].append(br)
    if at == "with":
        usable = [b for b in branches if not b.get("proc") and b["with"] != "Set{1, 2}"]  # there `i` is a number
        if not usable:
            at = "top"
        else:
            br = r.choice(usable)
            br["with"] = br["with"] or over
    stmt = fault_statement(m, r, kind, cls, br["with"] not in (None, "Set{1, 2}"))
    if at == "if":
        conds = ["self.d = 0", "self.d < 2", "self.h.n = 0" if full else "self.h.n < 2", "self.r = 1"]
        cond = r.choice(conds)
        stmt = r.choice((f"if {cond} then {stmt} end", f"if {cond} then self.d := self.d else {stmt} end"))
    if at == "aftercall" and not any(re.search(r"\.\w+\(\d*\w*[^)]*\)$", x) for x in br["stmts"]
                                     if x.split(".")[-1].startswith(("add", "outer", "flip", "bump", "mark",
                                                                     "touch", "note", "take", "make"))):
        if "Hub::flip" not in m["ops"]:
            m["ops"]["Hub::flip"] = {"cls": "Hub", "sig": "flip()", "decl": "", "body": ["self.f := not self.f"],
                                     "pre": [], "post": []}
        br["stmts"].append("self.h.flip()")
    br["fault"] = {"stmt": stmt, "first": at == "top"}
    m["fault"] = {"at": at, "kind": kind, "stmt": stmt}


def unfaulted(m):
    """The same model without the planted statement."""
    c = copy.deepcopy(m)
    f = c.pop("fault", None)
    for o in c["ops"].values():
        for st in o.get("steps", []):
            st["stmts"] = [x for x in st["stmts"] if not f or x != f["stmt"]]
    for steps in c["classes"].values():
        for st in steps:
            for br in st["branches"]:
                br.pop("fault", None)
    return c


def render_branch(b, kind):
    body = list(b["stmts"])
    f = b.get("fault")
    if f:
        body.insert(0 if f["first"] else len(body), f["stmt"])
    body = body or ["self.d := self.d"]
    if b["guard"] and kind != "count":
        body.insert(0, f"await {b['guard']}")
    text = "; ".join(body)
    if b["guard"] and kind == "count":
        text = f"if {b['guard']} then {text} end"
    if b["with"]:
        text = f"with i in {b['with']} do {text} end"
    return text


def render_steps(steps):
    out = []
    for n, s in enumerate(steps):
        nxt = 9 if n == len(steps) - 1 else n + 1
        br = s["branches"][0]
        if br.get("proc"):  # the call ends the step, so the position is set before it
            stmts = list(br["stmts"])
            if br.get("fault"):
                stmts.insert(0 if br["fault"]["first"] else len(stmts), br["fault"]["stmt"])
            if br["guard"] and s["kind"] != "count":
                stmts.insert(0, f"await {br['guard']}")
            if s["kind"] == "seq":
                stmts.append(f"self.at := {nxt}")
            text = "; ".join(stmts + [br["proc"]])
            if s["kind"] == "count":
                text = f"if {br['guard']} then {text} end" if br["guard"] else text
                out.append(f"label {s['label']}: while self.r < 2 do\n      self.r := self.r + 1; {text}\n    end")
            else:
                out.append(f"label {s['label']}: {text}")
            continue
        bs = [render_branch(b, s["kind"]) for b in s["branches"]]
        inner = bs[0] if len(bs) == 1 else "either " + " | ".join(bs) + " end"
        if s["kind"] == "loop":
            if len(bs) == 1:
                inner = f"either {bs[0]} | await false end"
            out.append(f"label {s['label']}: while true do\n      {inner}\n    end")
        elif s["kind"] == "count":
            out.append(f"label {s['label']}: while self.r < 2 do\n      self.r := self.r + 1; {inner}\n    end")
        else:
            out.append(f"label {s['label']}: {inner}; self.at := {nxt}")
    return ";\n    ".join(out)


def render(m):
    full = m["profile"] == "full"
    body_ = m["profile"] == "body"
    dl = "true" if m["deadlock"] else "false"
    out = [f'@tla(init="World::setup", invariants="every-state", checkDeadlock="{dl}")\nmodel M\n']
    if full:
        out.append("enum Mode { off, on, busy }\nenum Light { off, red }\n")
    s = ["declare h : Hub" + "".join(f", {p['name']}v : {p['cls']}" for p in m["procs"])
         + (", i : Item" if full or body_ else ""),
         "h := new Hub('h')", "h.n := 0", "h.f := false"]
    if full:
        s.append("h.m := Mode::off")
        for k in (1, 2):
            s += [f"i := new Item('i{k}')", f"i.k := {k - 1}", "i.l := Light::off"]
            if k <= m["items_in"]:
                s.append("insert (h, i) into Has")
    if body_:
        s += ["i := new Item('i1')", "i.k := 0", "h.a := i", "i := new Item('i2')", "i.k := 1"]
        if m["items_in"] == 2:
            s.append("insert (h, h.a) into Rec")
    for p in m["procs"]:
        v = p["name"] + "v"
        s += [f"{v} := new {p['cls']}('{p['name']}')", f"{v}.h := h", f"{v}.d := 0", f"{v}.r := 0", f"{v}.at := 0"]
        if full and p["linked"]:
            s.append(f"insert ({v}, h) into Uses{p['cls']}")
    out.append('@tla(objects="1")\nclass World\noperations\n  setup()\n  begin\n    ' + s[0] + ";\n    "
               + ";\n    ".join(s[1:]) + "\n  end\nend\n")

    def ops_of(cls):
        text = []
        for name, o in m["ops"].items():
            if o["cls"] != cls:
                continue
            code = o["body"] or ["self.d := self.d" if cls != "Hub" else "self.n := self.n"]
            if "steps" in o:
                code = [f"label {st['label']}: " + "; ".join(st["stmts"]) for st in o["steps"]]
            text.append(f"  {o['sig']}\n  begin\n    {o['decl']}\n    " + ";\n    ".join(code) + "\n  end")
            text += [f"    pre {n}: {e}" for n, e in o["pre"]]
            text += [f"    post {n}: {e}" for n, e in o["post"]]
        return "\n".join(text)

    hub = '@tla(objects="1")\nclass Hub\nattributes\n  n : Integer\n  f : Boolean\n'
    if full:
        hub += "  m : Mode\n  last : Item\n"
    if body_:
        hub += "  a : Item\n  last : Item\n"
    hubops = ops_of("Hub")
    if full:
        hubops = ("  canAdd(x : Integer) : Boolean = self.n + x < 3\n"
                  "  canTake(j : Item) : Boolean = self.items->includes(j) and self.rec->excludes(j)\n") + hubops
    out.append(hub + ("operations\n" + hubops + "\n" if hubops else "") + "end\n")
    if full:
        out.append('@tla(objects="3")\nclass Item\nattributes\n  k : Integer\n  l : Light\n  m : Mode\nend\n')
    if body_:
        out.append('@tla(objects="2")\nclass Item\nattributes\n  k : Integer\nend\n')
    for cls, steps in m["classes"].items():
        n = sum(1 for p in m["procs"] if p["cls"] == cls)
        t = f'@tla(objects="{n}")\nclass {cls}\nattributes\n  d : Integer\n  r : Integer\n  at : Integer\n  h : Hub\n'
        if full:
            t += "  m : Mode\n  it : Item\n"
        if body_:
            t += "  it : Item\n"
        ops = ops_of(cls)
        t += "operations\n" + (ops + "\n" if ops else "")
        body = render_steps(steps)
        decl = "declare t : Integer;\n    " if re.search(r"\bt :=", body) else ""
        t += f"  process run()\n  begin\n    {decl}{body}\n  end\nend\n"
        out.append(t)
    if full:
        out.append("association Has between\n  Hub[0..1] role owner\n  Item[*] role items\nend\n"
                   "association Rec between\n  Hub[0..1] role recorder\n  Item[*] role rec subsets items\nend\n")
        for cls in m["classes"]:
            role = "workers" if cls == "W" else "others"
            out.append(f"association Uses{cls} between\n  {cls}[*] role {role}\n  Hub[0..1] role hub\nend\n")
    if body_:
        out.append("association Rec between\n  Hub[*] role recorder\n  Item[*] role rec\nend\n")
    out.append("constraints\n")
    for ctx, name, expr in m["invs"]:
        out.append(f"context {ctx} inv {name}:\n  {expr}\n")
    return "\n".join(out)


# ------------------------------------------------------------------ USE shell

class Shell:
    """One USE JVM, driven through a pipe. A failed contract pauses USE until `c`."""

    def __init__(self, home, work):
        self.home, self.work, self.n = home, work, 0
        self.start()

    def start(self):
        env = dict(os.environ)
        env.pop("JAVA_TOOL_OPTIONS", None)
        env["_JAVA_OPTIONS"] = "-Xmx1g -XX:TieredStopAtLevel=1"  # TLC, a child of USE, inherits it
        self.p = subprocess.Popen(["java", "-jar", os.path.join(self.home, "lib", "use-gui.jar"), f"-H={self.home}", "-nogui",
                                   "-nr"], stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                  text=True, errors="replace", cwd=self.work, env=env)
        self.q = queue.Queue()
        threading.Thread(target=self._read, daemon=True).start()

    def _read(self):
        out, lines = self.p.stdout, self.q
        for line in out:
            lines.put(line.rstrip("\n"))
        lines.put(None)

    def restart(self, why):
        self.close()
        self.start()
        raise Skip(why)

    def _send(self, cmds):
        self.n += 1
        mark = f"MK{self.n}"
        self.p.stdin.write("".join(c + "\n" for c in cmds) + f"?'{mark}'\n")
        self.p.stdin.flush()
        out = []
        while True:
            try:
                line = self.q.get(timeout=90)
            except queue.Empty:
                self.restart("USE does not answer: " + " | ".join(out[-5:]))
            if line is None:
                self.restart("USE died: " + " | ".join(out[-5:]))
            if f"'{mark}' : String" in line:
                return out
            if not line.startswith("Picked up "):
                out.append(re.sub(r"^(use> |> )+", "", line))

    def cmd(self, *cmds):
        """Runs commands. Only the last one may pause."""
        out = chunk = self._send(cmds)
        while any("Evaluation is paused" in x for x in chunk):
            if len(out) > 20000:
                raise Skip("USE stays paused")
            chunk = self._send(["c"])
            out = out + chunk
        return out

    def close(self):
        self.p.kill()
        self.p.wait()


# ------------------------------------------------------------------ truth

def state_query(m):
    full = m["profile"] == "full"
    body_ = m["profile"] == "body"
    parts = ["hub = Hub.allInstances()->collectNested(h | Tuple{n = h.n, f = h.f"
             + (", m = h.m, last = h.last, items = h.items, rec = h.rec" if full else "")
             + (", last = h.last, rec = h.rec" if body_ else "") + "})"]
    for cls in m["classes"]:
        parts.append(f"{cls.lower()} = {cls}.allInstances()->collectNested(w | Tuple{{o = w, d = w.d, r = w.r, at = w.at"
                     + (", m = w.m, it = w.it, hub = w.hub" if full else "") + (", it = w.it" if body_ else "") + "})")
    if body_:
        parts.append("item = Item.allInstances()->collectNested(j | Tuple{o = j, k = j.k})")
    if full:
        parts.append("item = Item.allInstances()->collectNested(j | Tuple{o = j, k = j.k, l = j.l, m = j.m})")
    return "?Tuple{" + ", ".join(parts) + "}"


DISABLED = ("is disabled", "the step is disabled", "needs a choice", "is still blocked", "is not between",
            "of its", "is done")


def violations_of(out):
    """The violations that one `step p` reports, or an empty set for a disabled choice."""
    text = "\n".join(out)
    found = set()
    for kind, op, block in re.findall(r"\[Error\] \d+ (pre|post)conditions? in operation call `(\w+::\w+)\(.*?:\n"
                                      r"(.*?)(?=call stack|\Z)", text, re.S):
        found |= {(kind, op, n) for n in re.findall(r"^  (\w+): ", block, re.M)}
    if not found:
        for line in out:
            if "rror" in line and not any(d in line for d in DISABLED):
                found.add(("error", "", line.strip()[:400]))
    return found


def truth(shell, m, path, names):
    out = shell.cmd(f"open {path}")
    if not any(x.startswith("Model M ") for x in out):
        raise Skip("USE does not compile: " + " | ".join(out[-4:]))
    setup = ["reset", "!new World('w0')", "!w0.setup()"]
    query = state_query(m)
    found, seen, trace = set(), {}, {}
    stuck = []  # paths to states where only refused statements keep a process from moving
    creates = any("new Item" in x for o in m["ops"].values() for x in o["body"])

    def replay(path_):
        out_ = shell.cmd(*setup, *[f"step {s}" for s in path_])
        if any("rror" in x for x in out_):
            raise Skip(f"replay failed: {path_}: {[x for x in out_ if 'rror' in x][:3]}")

    def observe(path_):
        state = [x for x in shell.cmd(query) if x.startswith("-> ")]
        listing = [x for x in shell.cmd("step") if x.startswith("Process ")]
        if len(state) != 1 or len(listing) != len(m["procs"]):
            raise Skip(f"unreadable state after {path_}: {state} {listing}")
        return state[0], tuple(listing)

    def reject(name, path_):
        found.add(("inv", "", name))
        trace.setdefault(name, path_)

    def ask(path_):
        """The invariants as queries, for a state where a step fails a contract. There `check` can pause, and it
        evaluates on a second thread, so its transcript is not reliable. A query pauses on the shell's own thread."""
        for ctx, name, expr in m["invs"]:
            head, _, cls = ctx.rpartition(" : ")
            body = f"{cls}.allInstances()->forAll({head or 'self'} | {expr})"
            value = [x for x in shell.cmd("?" + body) if x.startswith("-> ")]
            if not value or not value[-1].startswith("-> true"):
                reject(name, path_)

    def check(path_):
        text = "\n".join(shell.cmd("check"))
        head, _, rest = text.partition("checking invariants")
        structure = re.search(r"checking structure\.\.\.\n(.*?)checked structure", head, re.S)
        if structure and structure.group(1).strip():
            found.add(("structure", "", structure.group(1).strip()[:120]))
            trace.setdefault("structure", path_)
        verdicts = {}
        for entry in re.split(r"checking invariant \(", rest)[1:]:
            name = re.match(r"\d+\) `[^']*::(\w+)'", entry)
            verdict = re.search(r"(?:': |^)(OK|FAILED|N/A)\.?$", entry, re.M)
            if name and verdict:
                verdicts[name.group(1)] = verdict.group(1)
        if set(verdicts) != set(names):
            raise Skip(f"check read {sorted(verdicts)} of {sorted(names)}: {text[-600:]}")
        for n, v in verdicts.items():
            if v != "OK":
                reject(n, path_)

    replay(())
    root = observe(())
    seen[root] = ()
    frontier = [()]
    while frontier:
        nxt = []
        for here in frontier:
            replay(here)
            dirty, moved, contract, ran, refused = False, False, False, False, False
            for proc in m["procs"]:
                todo = [()]
                while todo:
                    ch = todo.pop(0)
                    if dirty:
                        replay(here)
                        dirty = False
                    step = " ".join((proc["name"],) + tuple(map(str, ch)))
                    out = shell.cmd(f"step {step}")
                    text = "\n".join(out)
                    if "needs a choice" in text:
                        options = [int(x) for x in re.findall(r"(?:: |, )(\d+) for ", text)]
                        if not options or len(ch) > 3:
                            raise Skip("choice list unreadable: " + text[:300])
                        todo += [ch + (o,) for o in sorted(set(options))]
                        continue
                    if "error in the program" in text:
                        raise Skip("USE crashed in step " + step)
                    v = violations_of(out)
                    if v:
                        found |= v
                        moved = True
                        contract = contract or any(x[0] in ("pre", "post") for x in v)
                        for x in v:
                            trace.setdefault(x[2], here + (step,))
                        refused = refused or any(x[0] == "error" for x in v)
                        ran = ran or any(x[0] != "error" for x in v)
                        dirty = dirty or creates  # an undone `new` may still move USE's name counter
                        continue
                    if "rror" in text:
                        continue
                    dirty = True
                    if f"Process {proc['name']} blocked" in text:
                        continue
                    state = observe(here + (step,))
                    moved = ran = True
                    if state not in seen:
                        seen[state] = here + (step,)
                        if len(seen) > MAX_STATES:
                            raise Skip("too many states")
                        nxt.append(here + (step,))
            replay(here)
            (ask if contract else check)(here)
            if not moved and m["deadlock"]:
                listing = [x for x in shell.cmd("step") if x.startswith("Process ")]
                if not all(x.endswith("is done.") for x in listing):
                    found.add(("deadlock", "", "deadlock"))
                    trace.setdefault("deadlock", here)
            if refused and not ran and m["deadlock"]:
                stuck.append(here)
        frontier = nxt
    return found, len(seen), trace, bool(stuck)


# ------------------------------------------------------------------ plugin and comparison

def plugin(shell, tlc, path, folder):
    out_dir = os.path.join(folder, "out")
    shutil.rmtree(out_dir, ignore_errors=True)
    out = shell.cmd(f"open {path}", f"tla -check -tlc {tlc} {out_dir}")
    try:
        with open(os.path.join(out_dir, "tla-verdict.json"), encoding="utf-8") as fh:
            verdict = json.load(fh)
    except (OSError, ValueError):
        line = next((x for x in out if "tla:" in x and "rror" in x), "no verdict file")
        verdict = {"outcome": "no_verdict", "message": line}
    verdict["console"] = [x for x in out if "tla" in x]
    return verdict


def dropped_invariants(v):
    """The invariants that the plugin removed, where it removed nothing else: the rest is still compared."""
    removed = [x for x in v.get("slice", []) if x.get("status") == "removed"]
    if v.get("refusals") or v["outcome"] == "refused" or any(x.get("kind") != "invariant" for x in removed):
        return {}
    return {x["element"].split("::")[-1]: x.get("code", "removed") for x in removed}


def refusal(v):
    if dropped_invariants(v):
        return None
    codes = sorted({x["code"] for x in v.get("slice", []) if x.get("status") == "removed" and "code" in x}
                   | {x["code"] for x in v.get("refusals", [])})
    if "TLC_OUTPUT_UNKNOWN" in codes + [v.get("message", "")]:
        return None  # TLC stopped on the spec: USE's answer decides, so this is compared, as LOUD
    if v["outcome"] == "refused" or codes:
        return "+".join(codes) or "refused"
    if v["outcome"] == "no_verdict":
        m = re.search(r"tla: ([A-Z_]+)", v["message"])
        if m and m.group(1) != "TLC_OUTPUT_UNKNOWN":
            return m.group(1)
    return None


def about(error, message):
    """Does the plugin's message speak of the kind of fault that USE's run-time error reports?"""
    text = message.lower()
    link = re.search(r"\blinks?\b|insert", text) is not None
    undefined = "undefined" in text
    if "Await condition" in error:
        return undefined and "await" in text
    if "await" in text:
        return False
    if "already exist" in error:
        return link and re.search(r"already|exists|twice|duplicate", text) is not None
    if "of rValue" in error:
        return link and undefined
    if re.search(r"value of expression `.*' is undefined", error):
        return undefined and not link
    return True


def shortest(found, trace):
    """The shortest list of shell steps after `init` that reaches something USE rejects, errors first."""
    for kinds in (("error",), ("pre", "post", "inv", "structure", "deadlock")):
        paths = [(len(p), p, key) for kind, _, key in found if kind in kinds for k, p in trace.items() if k == key]
        if paths:
            _, path, key = min(paths)
            steps = "; ".join(f"step {s}" for s in path) or "(initial state)"
            return f" :: shortest: {steps} -> {key}"
    return ""


def missed_invariant(found, v, trace, enabled):
    """TLC runs with one worker, breadth first: it checks a state's invariants when it finds the state, before it
    takes a step of any state as deep. So where USE's shallowest failed invariant is above every refused step and
    deadlock, the plugin must report an invariant that fails at that depth."""
    depth = {k: len(trace[k]) for kind, _, k in found if kind == "inv" and k in trace}
    if "structure" in trace:
        depth["structure"] = len(trace["structure"])
    if not depth:
        return None
    least = min(depth.values())
    steps = [len(trace[k]) for kind, _, k in found if kind in ("error", "pre", "post") and k in trace]
    # With oclIsEnabled() in an invariant, TLC may already meet a refused step while it checks a state as deep.
    if steps and min(steps) <= least + (1 if enabled else 0):
        return None
    if "deadlock" in trace and len(trace["deadlock"]) < least:
        return None
    first = sorted(n for n, d in depth.items() if d == least)
    got = [n.split("::")[-1] for n in v.get("violated") or []] if v["outcome"] == "invariant_violated" else []
    if got and (set(got) & set(first) or "structure" in first):
        return None
    return (f"USE's first failure is invariant {first} after {least} steps; plugin says {v['outcome']} "
            f"{v.get('violated', '')} {v.get('message', '')[:160]}")


def compare(found, states, v, names, trace=None):
    """(class or None, detail). `found` is what USE rejects, `v` is the plugin's verdict."""
    outcome = v["outcome"]
    if outcome == "partial_pass":
        outcome = "pass"  # nothing was removed (that is a refusal): the run passed and says what never ran
    message = v.get("message", "") or " ".join(v.get("console", []))
    use = sorted(" ".join(x for x in f if x) for f in found)
    if outcome == "pass":
        if found:
            return "SILENT", f"plugin passes, USE rejects: {use[:4]}{shortest(found, trace or {})}"
        got = v.get("distinct_states", -1)
        if got != states:
            return ("SILENT" if got < states else "STATES"), f"plugin {got} states, USE {states}"
        return None, ""
    said = f"{outcome} {v.get('violated', '')} {message[:200]}"
    ok, cls = False, "ALARM"
    if outcome == "invariant_violated":
        got = [n.split("::")[-1] for n in v.get("violated", [])]
        kinds = {f[0] for f in found}
        ok = bool(got) and all(("inv", "", n) in found or (n not in names and "structure" in kinds) for n in got)
    elif outcome == "deadlock":
        ok = ("deadlock", "", "deadlock") in found
    elif "TLC_OUTPUT_UNKNOWN" in message:
        cls = "LOUD"
    else:
        word = lambda w: re.search(rf"(?<!\w){re.escape(w)}(?!\w)", message) is not None
        contracts = [f for f in found if f[0] in ("pre", "post")]
        ok = any(word(op) and word(n) for _, op, n in contracts) or (
            outcome == "evaluation_error" and any(f[0] == "error" and about(f[2], message) for f in found))
        if not ok:
            cls = "ALARM" if re.search(r"(Hub|W|V)::\w+.*(condition|\bpre|\bpost)", message) else "LOUD"
    if ok:
        return None, ""
    return cls, (f"plugin says {said.strip()}; USE rejects {use[:4] or 'nothing'} over {states} states"
                 + shortest(found, trace or {}))


def known_body(shell, tlc, m, folder, found, states, stuck, v):
    """The known defect: the spec only disables a step that holds a statement USE cannot run. Then a pass has
    exactly USE's states (USE undoes such a step), TLC reports a deadlock where only refused steps remain, or
    the plugin refuses a run with no step.
    The same model without the planted statement must show no difference."""
    if not m.get("fault") or not any(f[0] == "error" for f in found):
        return False
    passed = v["outcome"] in ("pass", "partial_pass") and v.get("distinct_states") == states \
        and all(f[0] == "error" for f in found)
    idle = v["outcome"] == "no_step" and states == 1 and all(f[0] == "error" for f in found)
    if not (passed or idle or (v["outcome"] == "deadlock" and stuck)):
        return False
    return judge(shell, tlc, unfaulted(m), folder + "-unfaulted", attribute=False)[0] in ("agree", "refused")


def judge(shell, tlc, m, folder, attribute=True):
    """('agree'|'refused'|'skipped'|class, detail, info)."""
    shutil.rmtree(folder, ignore_errors=True)
    os.makedirs(folder)
    path = os.path.join(folder, "M.use")
    with open(path, "w", encoding="utf-8") as fh:
        fh.write(render(m))
    names = [n for _, n, _ in m["invs"]]
    try:
        v = plugin(shell, tlc, path, folder)
        code = refusal(v)
        if code and code != "ONLY_INITIAL_STATES":
            return "refused", code, {}
        found, states, trace, stuck = truth(shell, m, path, names)
        dropped = dropped_invariants(v)
        found = {f for f in found if not (f[0] == "inv" and f[2] in dropped)}
        names = [n for n in names if n not in dropped]
    except Skip as e:
        return "skipped", str(e), {}
    if code:  # the plugin saw no step run; where USE reports an error it had to say which
        if not any(f[0] == "error" for f in found):
            return "refused", code, {}
        cls, detail = "LOUD", f"plugin refuses {code}; USE rejects {sorted(f[2] for f in found)[:3]}" \
            + shortest(found, trace)
        v = dict(v, outcome="no_step")
    else:
        cls, detail = compare(found, states, v, names, trace)
        if not cls:
            missed = missed_invariant(found, v, trace, any("oclIsEnabled" in e for _, _, e in m["invs"]))
            if missed:
                cls, detail = "SILENT", missed + shortest(found, trace)
    known = bool(cls) and attribute and known_body(shell, tlc, m, folder, found, states, stuck, v)
    if cls:
        with open(os.path.join(folder, "difference.json"), "w", encoding="utf-8") as fh:
            json.dump({"class": cls, "detail": detail, "use_rejects": sorted(found), "use_states": states,
                       "use_traces": trace, "plugin": v, "planted": m.get("fault"), "known_body_defect": known},
                      fh, indent=1)
    procs = {k for k, o in m["ops"].items() if "steps" in o}
    errors = [f[2] for f in found if f[0] == "error"]
    refused_step = bool(errors) or any(f[0] in ("pre", "post") for f in found)
    reads = [n for _, n, e in m["invs"] if "oclIsEnabled" in e and n.startswith("En")]
    cover = {}
    for a in m.get("awaits", []):
        cover["await@" + a["at"]] = 1
    if m.get("awaits"):
        cover["await"] = 1
        cover["await_undefined"] = int(any("Await condition" in e for e in errors))
    if any(o["pre"] for k, o in m["ops"].items() if k in procs):
        cover["procpre"] = 1
        cover["procpre_refuses"] = int(any(f[0] == "pre" and f[1] in procs for f in found))
    if reads:
        cover["enabled_inv"] = 1
        cover["enabled_over_refused"] = int(refused_step and any(n in names for n in reads))
        cover["enabled_inv_fails"] = int(any(f[0] == "inv" and f[2] in reads for f in found))
    if dropped:
        cover["invariants_dropped"] = 1
    info = {"states": states, "cover": cover, "kinds": sorted({f[0] for f in found}) or ["pass"], "known": known,
            "errors": errors, "outcome": v["outcome"]}
    return cls or "agree", detail, info


# ------------------------------------------------------------------ reduce

def deletions(m):
    """Every model with one part less."""
    def edit(f):
        c = copy.deepcopy(m)
        f(c)
        return c
    if len(m["procs"]) > 1:
        for i in range(len(m["procs"])):
            def drop(c, i=i):
                gone = c["procs"].pop(i)["cls"]
                if all(p["cls"] != gone for p in c["procs"]):
                    del c["classes"][gone]
                    c["ops"] = {k: o for k, o in c["ops"].items() if o["cls"] != gone}
            yield edit(drop)
    for i in range(len(m["invs"])):
        yield edit(lambda c, i=i: c["invs"].pop(i))
    for cls, steps in m["classes"].items():
        for s, st in enumerate(steps):
            if len(steps) > 1:
                yield edit(lambda c, cls=cls, s=s: c["classes"][cls].pop(s))
            for b, br in enumerate(st["branches"]):
                if len(st["branches"]) > 1:
                    yield edit(lambda c, cls=cls, s=s, b=b: c["classes"][cls][s]["branches"].pop(b))
                if br["guard"]:
                    yield edit(lambda c, cls=cls, s=s, b=b: c["classes"][cls][s]["branches"][b].update(guard=None))
                for x in range(len(br["stmts"])):
                    yield edit(lambda c, cls=cls, s=s, b=b, x=x: c["classes"][cls][s]["branches"][b]["stmts"].pop(x))
    if m.get("fault"):
        yield unfaulted(m)
    for cls, steps in m["classes"].items():
        for s, st in enumerate(steps):
            for b, br in enumerate(st["branches"]):
                if br.get("proc"):
                    yield edit(lambda c, cls=cls, s=s, b=b: c["classes"][cls][s]["branches"][b].pop("proc"))
                if br["with"] and not (br.get("fault") and re.search(r"\bi\b", br["fault"]["stmt"])):
                    yield edit(lambda c, cls=cls, s=s, b=b: c["classes"][cls][s]["branches"][b].update({"with": None}))
    for k, o in m["ops"].items():
        for i in range(len(o.get("steps", []))):
            if len(o["steps"]) > 1:
                yield edit(lambda c, k=k, i=i: c["ops"][k]["steps"].pop(i))
        yield edit(lambda c, k=k: c["ops"].pop(k))
        for part in ("pre", "post", "body"):
            for i in range(len(o[part])):
                yield edit(lambda c, k=k, part=part, i=i: c["ops"][k][part].pop(i))


def causes(folder):
    """What USE rejects in a kept difference, by kind, so that --reduce keeps the cause and not only the class."""
    with open(os.path.join(folder, "difference.json"), encoding="utf-8") as fh:
        rejects = json.load(fh)["use_rejects"]
    kind = lambda e: next((w for w in ("Await condition", "already exist", "of rValue", "of expression") if w in e), e)
    return {kind(text) if k == "error" else k for k, _, text in rejects}


def reduce(shell, tlc, m, work):
    folder = os.path.join(work, f"reduce-{m['seed']}")
    cls, detail, _ = judge(shell, tlc, m, folder)
    if cls not in CLASSES:
        print(f"seed {m['seed']}: {cls} {detail}: nothing to reduce")
        return 2
    wanted = causes(folder)
    changed = True
    while changed:
        changed = False
        for c in deletions(m):
            if judge(shell, tlc, c, folder)[0] == cls and causes(folder) and causes(folder) <= wanted:
                m, changed = c, True
                break
    cls, detail, _ = judge(shell, tlc, m, folder)
    print(f"seed {m['seed']}: {cls}: {detail}\nreduced model: {folder}/M.use")
    return 1


# ------------------------------------------------------------------ main

def main(argv):
    profile, verbose, args = "full", False, []
    it = iter(argv)
    for a in it:
        if a == "--profile":
            profile = next(it)
        elif a == "-v":
            verbose = True
        else:
            args.append(a)
    if len(args) != 5:
        print(__doc__)
        return 2
    home, tlc, work = (os.path.abspath(x) for x in args[:3])
    os.makedirs(work, exist_ok=True)
    shell = Shell(home, work)
    try:
        if args[3] == "--reduce":
            return reduce(shell, tlc, gen(int(args[4]), profile), work)
        first, count = int(args[3]), int(args[4])
        start = time.time()
        tally = dict.fromkeys(("agree", "refused", "skipped") + CLASSES, 0)
        codes, kinds, states = {}, {}, 0
        known, planted, reached = 0, {}, {}
        cover, dropped = {}, {}
        for seed in range(first, first + count):
            folder = os.path.join(work, f"seed-{seed}")
            m = gen(seed, profile)
            res, detail, info = judge(shell, tlc, m, folder)
            tally[res] += 1
            known += bool(info.get("known"))
            f = m.get("fault")
            if f and info:  # a planted model that USE searched
                for key in (f["kind"], f["at"]):
                    planted[key] = planted.get(key, 0) + 1
                    reached[key] = reached.get(key, 0) + bool(info["errors"])
            states += info.get("states", 0)
            for key, n in info.get("cover", {}).items():
                cover[key] = cover.get(key, 0) + n
            for k in info.get("kinds", []):
                kinds[k] = kinds.get(k, 0) + 1
            if res == "refused":
                codes[detail] = codes.get(detail, 0) + 1
            if res in CLASSES:
                tag = "known=body-statement " if info.get("known") else ""
                fault = f" planted={f['kind']}@{f['at']} `{f['stmt']}`" if f else ""
                print(f"DIFF seed={seed} class={res} {tag}model={folder}/M.use{fault} :: {detail}", flush=True)
            else:
                if verbose:
                    print(f"seed={seed} {res} {detail[:400]} {info}", flush=True)
                if res != "skipped":
                    shutil.rmtree(folder, ignore_errors=True)
        compared = tally["agree"] + sum(tally[c] for c in CLASSES)
        print(f"SUMMARY models={count} compared={compared} agree={tally['agree']} refused={tally['refused']}"
              f"({' '.join(f'{k}:{n}' for k, n in sorted(codes.items())) or '-'}) skipped={tally['skipped']} "
              + " ".join(f"{c}={tally[c]}" for c in CLASSES) + f" known_body={known}"
              + " planted_refused_by_USE(" + " ".join(f"{k}:{reached[k]}/{n}" for k, n in sorted(planted.items()))
              + ")"
              + " covered(" + " ".join(f"{k}:{n}" for k, n in sorted(cover.items())) + ")"
              + f" use_states={states} use_verdicts({' '.join(f'{k}:{n}' for k, n in sorted(kinds.items()))}) "
              f"seconds={time.time() - start:.0f}")
        if any(tally[c] for c in CLASSES):
            return 1
        return 0 if count and compared * 2 >= count else 2
    finally:
        shell.close()


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
