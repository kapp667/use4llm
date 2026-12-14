#!/usr/bin/env python3
"""Checks that TLC's liveness verdict on the TLA+ that the plugin generates is the verdict of USE's own behavior.

Usage: python3 -I liveness_check.py <USE home> <plugin jar> <tla2tools.jar> [--jobs N] [--keep DIR]

Two sides, written apart:
- TLC side: for each member of a counter family and each fairness (none, weak, strong, angle), the real USE
  shell with the plugin jar runs `tla -check` on the member's model. The violated properties are the names
  on the `PROPERTY_VIOLATED` or `INVARIANT_VIOLATED` line, or none when the shell prints no error.
- Reference side: USE's own state graph of the family (from the real shell: initial state, then each
  operation from each counter value) and a fair-cycle search written from the definitions in
  `reference_violations`. It knows nothing of the plugin's code or of the generated spec.
Every pair must give the same set of violated properties. See SKILL.md.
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

BOUND = 3
# Every operation of the family: name -> (precondition, body). The counter `n` stays in 0..BOUND.
OPS = {
    "up": ("self.n < 3", "self.n := self.n + 1"),
    "down": ("self.n > 0", "self.n := self.n - 1"),
    "jump": ("self.n = 1", "self.n := 3"),
    "drop": ("self.n = 3", "self.n := 0"),
    "park": ("self.n = 2", "self.n := 0"),
    "back": ("self.n = 3", "self.n := 2"),
    "first": ("self.n = 0", "self.n := 1"),
}
# The members: the operations of each model. Each member is chosen so that some verdict differs between
# two fairness columns (checked by `scope_discriminates`).
MEMBERS = {
    "mono": ["up"],
    "cycle": ["up", "drop"],
    "park": ["up", "park", "back"],
    "walk": ["down", "jump", "first"],
}
FAIRNESS = ["none", "weak", "strong", "angle"]
# Always properties: name -> state predicate over n. Eventually: name -> Q. Leads-to: name -> (P, Q).
# `expr` is the Boolean query USE gets; `py` is the same predicate for the reference side.
ALWAYS = {"inRange": ("self.n >= 0 and self.n <= 3", lambda n: 0 <= n <= 3),
          "notThree": ("self.n < 3", lambda n: n < 3)}
EVENTUALLY = {"isThree": ("self.n = 3", lambda n: n == 3), "isZero": ("self.n = 0", lambda n: n == 0)}
LEADSTO = {"zeroIsThree": ("self.n = 0", lambda n: n == 0, "isThree"),
           "oneIsZero": ("self.n = 1", lambda n: n == 1, "isZero")}


MODEL_HEAD = """@tla(init="C::setup")
model Fam

@tla(objects="1")
class C
attributes
  n : Integer init: 0
operations
  setup()
  begin
    self.n := 0
  end

"""


def model_text(member, fairness, flavor="temporal", drop=frozenset()):
    """The USE model of one pair. Fairness goes on every operation of the member; `angle` is weak plus
    angle="true" on the first operation."""
    lines = [MODEL_HEAD]
    for i, op in enumerate(MEMBERS[member]):
        pre, body = OPS[op]
        key = {"none": "", "weak": ', fair="weak"', "strong": ', fair="strong"',
               "angle": ', fair="weak"' + (', angle="true"' if i == 0 and flavor == "temporal"
                                           and f"Angle_C_{op}" not in drop else "")}[fairness]
        lines += [f'  @tla(step="call"{key})', f"  {op}()", "  begin", f"    {body}", "  end", f"  pre p: {pre}", ""]
    for name, (expr, _) in (ALWAYS.items() if flavor == "always" else ()):
        lines += [f'  @tla(property="always")' if f"Always_C_{name}" not in drop else "", f"  {name}() : Boolean = {expr}", ""]
    for name, (expr, _) in (EVENTUALLY.items() if flavor == "temporal" else ()):
        lines += ['  @tla(property="eventually")' if f"Eventually_C_{name}" not in drop else "", f"  {name}() : Boolean = {expr}", ""]
    for name, (expr, _, q) in (LEADSTO.items() if flavor == "temporal" else ()):
        lines += [f'  @tla(leadsTo="{q}")' if f"LeadsTo_C_{name}_{q}" not in drop else "", f"  {name}() : Boolean = {expr}", ""]
    lines += ["end", ""]
    return "\n".join(lines)


def property_names(member, fairness):
    names = [f"Always_C_{n}" for n in ALWAYS] + [f"Eventually_C_{n}" for n in EVENTUALLY]
    names += [f"LeadsTo_C_{p}_{q}" for p, (_, _, q) in LEADSTO.items()]
    if fairness == "angle":
        names.append(f"Angle_C_{MEMBERS[member][0]}")
    return names


# ---- USE side -------------------------------------------------------------------------------------------

def run_use(use_home, plugin_jar, model, cmds, work, tag):
    """Runs the real USE shell with the plugin jar alone in lib/plugins. Returns stdout and stderr."""
    home = os.path.join(work, f"home-{tag}")
    os.makedirs(os.path.join(home, "lib", "plugins"))
    for entry in os.listdir(use_home):
        if entry != "lib":
            os.symlink(os.path.join(use_home, entry), os.path.join(home, entry))
    for entry in os.listdir(os.path.join(use_home, "lib")):
        if entry != "plugins":
            os.symlink(os.path.join(use_home, "lib", entry), os.path.join(home, "lib", entry))
    shutil.copy(plugin_jar, os.path.join(home, "lib", "plugins", "TlaPlugin.jar"))
    mpath, cpath = os.path.join(work, f"{tag}.use"), os.path.join(work, f"{tag}.cmd")
    open(mpath, "w").write(model)
    open(cpath, "w").write(cmds)
    r = subprocess.run(["java", "-jar", os.path.join(home, "lib", "use-gui.jar"), f"-H={home}", "-nogui", "-nr",
                        mpath, cpath], stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=300)
    shutil.rmtree(home)
    return r.stdout + r.stderr


def answers(transcript):
    """The values of `?` queries, keyed by the marker string that precedes them: {marker: [values]}."""
    out, key = {}, None
    for line in transcript.splitlines():
        m = re.match(r"-> '(M [^']*)' : String", line)
        if m:
            key = m.group(1)
            out[key] = []
        elif key and (v := re.match(r"-> (.*) : (Integer|Boolean)$", line)):
            out[key].append(v.group(1))
    return out


def use_graph(use_home, plugin_jar, work):
    """USE's own graph: initial value and, for every operation and counter value, whether the call is enabled
    and the value after it. Returns (initial, {op: {(s, t)}}) over the operations of OPS."""
    ops = list(OPS)
    body = MODEL_HEAD
    for op in ops:
        pre, b = OPS[op]
        body += f'  {op}()\n  begin\n    {b}\n  end\n  pre p: {pre}\n\n'
    body += "end\n"
    # Round 1: the initial state and the precondition of each operation in each state.
    c1 = ["!new C('c')", "!c.setup()", "?'M init'", "?c.n"]
    for n in range(BOUND + 1):
        for op in ops:
            c1 += ["reset", "!new C('c')", f"!c.n := {n}", f"?'M pre {op} {n}'",
                   "?" + OPS[op][0].replace("self", "c")]
    c1 += ["exit"]
    a1 = answers(run_use(use_home, plugin_jar, body, "\n".join(c1) + "\n", work, "graph1"))
    init = int(a1["M init"][0])
    enabled = [(op, n) for op in ops for n in range(BOUND + 1) if a1.get(f"M pre {op} {n}") == ["true"]]
    # Round 2: each enabled call, with the value after it.
    c2 = []
    for op, n in enabled:
        c2 += ["reset", "!new C('c')", f"!c.n := {n}", f"!c.{op}()", f"?'M post {op} {n}'", "?c.n"]
    c2 += ["exit"]
    a2 = answers(run_use(use_home, plugin_jar, body, "\n".join(c2) + "\n", work, "graph2"))
    edges = {op: set() for op in ops}
    for op, n in enabled:
        t = int(a2[f"M post {op} {n}"][0])
        if t != n:  # a step that keeps the state is a stutter, not a step of <<A>>_vars
            edges[op].add((n, t))
    return init, edges


def tlc_once(use_home, plugin_jar, tlc, member, fairness, flavor, drop, work, keep):
    """One `tla -check`: the set of violated property names that the shell reports, or ("error", line)."""
    tag = f"{member}-{fairness}-{flavor}-{len(drop)}"
    out = os.path.join(work, f"out-{tag}")
    transcript = run_use(use_home, plugin_jar, model_text(member, fairness, flavor, drop),
                         f"tla -check -tlc {tlc} {out}\nexit\n", work, tag)
    errors = [l for l in transcript.splitlines() if l.startswith("Error:")]
    if keep:
        open(os.path.join(keep, tag + ".transcript"), "w").write(transcript)
    if not errors:
        return set()
    m = re.match(r"Error: tla: (?:PROPERTY|INVARIANT)_VIOLATED (.*) after \d+ steps", errors[0])
    if not m:
        return ("error", errors[0])
    # The shell prints one name per violated property, joined by commas.
    return {x.strip() for x in m.group(1).split(",") if x.strip()}


def tlc_violations(use_home, plugin_jar, tlc, member, fairness, flavor, work, keep):
    """The violated properties of the pair. One TLC run reports the properties that one counterexample breaks,
    not all of them, so the properties it reports are taken out of the model and TLC runs again, until it
    reports none. The union is TLC's verdict on every property."""
    found = set()
    while True:
        got = tlc_once(use_home, plugin_jar, tlc, member, fairness, flavor, frozenset(found), work, keep)
        if isinstance(got, tuple):
            return got
        if not got or got <= found:
            return found
        found |= got


# ---- Reference side -------------------------------------------------------------------------------------
# Written from the TLA+ definitions, with no reference to the plugin.
#
# A behavior of Spec is an infinite sequence of states s0 s1 ... with s0 = Init and, for each i, either
# Next holds of (si, si+1) or si+1 = si ([Next]_vars). Spec adds, for each fair action A:
#   WF_vars(A) == <>[]ENABLED <<A>>_vars => []<><<A>>_vars
#   SF_vars(A) == []<>ENABLED <<A>>_vars => []<><<A>>_vars
# <<A>>_vars is A /\ vars' # vars. ENABLED <<A>>_vars holds in s when some step of A leaves s for another state.
# Over a finite graph, the states that a behavior visits infinitely often form a set T that is strongly
# connected through the steps inside T (a state with a stutter alone is strongly connected). Every such T
# is the tail of some behavior; the behavior takes a step of A infinitely often iff T holds an A-step.
# So T satisfies WF(A) unless A is enabled in every state of T and has no step inside T, and it
# satisfies SF(A) unless A is enabled in some state of T and has no step inside T.
#   []P              violated iff a reachable state has not P.
#   P ~> Q           violated iff some behavior reaches a state with P and not Q, then stays in states with
#                    not Q forever: from that state, a fair T inside the states with not Q is reachable
#                    through states with not Q.
#   eventually Q     is [](TRUE => <>Q), that is TRUE ~> Q, since the object exists in every state.
#   []<><<A>>_vars   violated iff some reachable fair T has no step of A inside it.

def reachable(start, steps, allowed=None):
    seen, todo = {start}, [start]
    while todo:
        x = todo.pop()
        for (a, b) in steps:
            if a == x and b not in seen and (allowed is None or b in allowed):
                seen.add(b)
                todo.append(b)
    return seen


def strongly_connected(T, steps):
    inside = {(a, b) for (a, b) in steps if a in T and b in T}
    return all(reachable(s, inside) >= T for s in T)


def fair_sets(region, steps, edges, fair):
    """Every T within `region` that a behavior can visit infinitely often under the fairness `fair`."""
    states = sorted(region)
    for k in range(1, len(states) + 1):
        for T in map(set, itertools.combinations(states, k)):
            if not strongly_connected(T, steps):
                continue
            ok = True
            for a, kind in fair.items():
                taken = any(s in T and t in T for (s, t) in edges[a])
                enabled = [any(s == x for (s, t) in edges[a]) for x in T]
                if (kind == "weak" and all(enabled) and not taken) or (kind == "strong" and any(enabled) and not taken):
                    ok = False
            if ok:
                yield T


def reference_violations(init, edges, ops, fairness):
    """The names of the violated properties of the pair, from USE's graph `edges` restricted to `ops`."""
    edges = {op: edges[op] for op in ops}
    steps = {e for v in edges.values() for e in v}
    fair = {} if fairness == "none" else {op: ("strong" if fairness == "strong" else "weak") for op in ops}
    reach = reachable(init, steps)
    bad = set()
    for name, (_, pred) in ALWAYS.items():
        if any(not pred(s) for s in reach):
            bad.add(f"Always_C_{name}")

    def leads(P, Q):
        for s0 in (s for s in reach if P(s) and not Q(s)):
            region = {s for s in reachable(s0, steps, {x for x in reach if not Q(x)}) if not Q(s)}
            if any(True for _ in fair_sets(region, steps, edges, fair)):
                return True
        return False

    for name, (_, q) in EVENTUALLY.items():
        if leads(lambda s: True, q):
            bad.add(f"Eventually_C_{name}")
    for name, (_, p, qname) in LEADSTO.items():
        if leads(p, EVENTUALLY[qname][1]):
            bad.add(f"LeadsTo_C_{name}_{qname}")
    if fairness == "angle":
        first = ops[0]
        if any(not any(s in T and t in T for (s, t) in edges[first]) for T in fair_sets(reach, steps, edges, fair)):
            bad.add(f"Angle_C_{first}")
    return bad


def scope_discriminates(init, edges):
    """The scope must hold a member where weak and strong differ, and one where none and weak differ."""
    rows = {(m, f): reference_violations(init, edges, ops, f) for m, ops in MEMBERS.items() for f in FAIRNESS}
    return (any(rows[(m, "weak")] != rows[(m, "strong")] for m in MEMBERS),
            any(rows[(m, "none")] != rows[(m, "weak")] for m in MEMBERS))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("use_home")
    ap.add_argument("plugin_jar")
    ap.add_argument("tlc")
    ap.add_argument("--jobs", type=int, default=2)
    ap.add_argument("--keep")
    args = ap.parse_args()
    use_home, jar, tlc = (os.path.abspath(p) for p in (args.use_home, args.plugin_jar, args.tlc))
    keep = os.path.abspath(args.keep) if args.keep else None
    if keep:
        os.makedirs(keep, exist_ok=True)
    work = tempfile.mkdtemp(prefix="liveness-")
    try:
        init, edges = use_graph(use_home, jar, work)
        print(f"USE initial value {init}; steps per operation: "
              + ", ".join(f"{op} {sorted(e)}" for op, e in edges.items()))
        # An invariant that breaks stops TLC before it checks a temporal property, so the always properties
        # run in a model of their own (flavor "always"), and the others in the flavor "temporal".
        pairs = [(m, f, fl) for m in MEMBERS for f in FAIRNESS for fl in ("temporal", "always")]
        with ThreadPoolExecutor(args.jobs) as ex:
            results = list(ex.map(lambda p: tlc_violations(use_home, jar, tlc, *p, work, keep), pairs))
        findings, violated_pairs = [], 0
        for (m, f, fl), got in zip(pairs, results):
            want = {n for n in reference_violations(init, edges, MEMBERS[m], f) if n.startswith("Always_") == (fl == "always")}
            violated_pairs += bool(want)
            if isinstance(got, tuple):
                findings.append(f"{m}/{f}/{fl}: the shell refused or failed: {got[1]}")
            elif got != want:
                findings.append(f"{m}/{f}/{fl}: TLC reports {sorted(got) or 'no violation'}, "
                                f"the reference gives {sorted(want) or 'no violation'}")
        wk, nw = scope_discriminates(init, edges)
        if not wk:
            findings.append("scope: no member where weak and strong fairness give different verdicts")
        if not nw:
            findings.append("scope: no member where none and weak fairness give different verdicts")
        cases = len(MEMBERS) * sum(len(property_names('mono', f)) for f in FAIRNESS)
        if findings:
            print(f"FAIL {len(findings)} findings in {len(pairs)} pairs")
            print("\n".join(findings))
            return 1
        print(f"PASS {len(pairs)} pairs, {cases} property verdicts, {violated_pairs} pairs with a violation")
        return 0 if pairs else 1
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
