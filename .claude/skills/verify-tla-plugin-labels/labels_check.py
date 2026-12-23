#!/usr/bin/env python3
"""Checks that the TLA+ the plugin generates for a labelled body with `await` has the states USE reaches.

Usage: python3 -I labels_check.py <USE home> <plugin jar> <tla2tools.jar> [--jobs N] [--keep DIR] [--only NAME]

For every body, start value and environment of the scope, the states that the real USE shell reaches through
`!s.put()`, `!s.body()` and `resume k` are compared with the states of the TLC graph of the generated spec.
See SKILL.md for the scope, the projection and the verdicts.
"""
import argparse
import os
import re
import shutil
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor

X = "self.x := self.x + 1"
Y = "self.y := self.y + 1"
G1, G2 = "self.n > 0", "self.n > 1"
# (name, statements, await guards in body order, numbers of concurrent calls). `label L:` is written in the text.
BODIES = [
    ("assign-await", f"{X}; await {G1}; {Y}", [G1], (1, 2)),
    ("label-await", f"{X}; label L: await {G1}; {Y}", [G1], (1, 2)),
    ("two-awaits", f"{X}; await {G1}; {X}; await {G2}; {Y}", [G1, G2], (1, 2)),
    ("await-first", f"await {G1}; {X}; label L: {Y}", [G1], (1, 2)),
    ("labels-await", f"label A: {X}; label B: await {G1}; {Y}", [G1], (1, 2)),
    ("label-between", f"await {G1}; label L: {X}; await {G2}; {Y}", [G1, G2], (1, 2)),
    ("labels-only", f"label A: {X}; label B: {Y}; {X}", [], (1, 2)),
    ("await-last", f"{X}; await {G1}", [G1], (1, 2)),
    ("if-await", f"{X}; if self.n < 1 then await {G1} end; {Y}", [G1], (1,)),
    ("if-else-await", f"if self.n < 1 then await {G1}; {X} else {Y} end", [G1], (1,)),
    ("loop-await", f"label T: while self.x < 2 do await {G1}; {X} end; {Y}", [G1], (1,)),
    ("loop-take", f"label T: while self.y < 2 do await {G1}; self.n := self.n - 1; {Y} end; {X}", [G1], (1,)),
    ("forward-goto", f"{X}; if self.n > 0 then goto L end; {Y}; label L: await {G2}; {X}", [G2], (1,)),
    ("back-goto", f"label L: {X}; if self.x < 2 then goto L end; {Y}", [], (1,)),
    ("back-goto-await", f"label L: await {G1}; self.n := self.n - 1; {X}; if self.x < 2 then goto L end", [G1], (1,)),
]
STARTS = (0, 1)  # n at creation
ENVS = ("put", "none")  # the environment: a producer put() that runs at most twice, or nothing
ATTRS = ("n", "x", "y", "puts")
PUTS_MAX = 2


def case_list(only=None):
    return [(name, text, guards, calls, n0, env) for name, text, guards, cs in BODIES if only in (None, name)
            for calls in cs for n0 in STARTS for env in ENVS]


def class_text(ops):
    return ("@tla(domain_Integer=\"-1..5\")\nmodel M\n\n@tla(objects=\"1\", step=\"new\")\nclass S\nattributes\n"
            "  n : Integer init: {n0}\n  x : Integer init: 0\n  y : Integer init: 0\n  puts : Integer init: 0\n"
            "operations\n" + ops + "end\n")


PUT_OP = ("  @tla(step=\"call\")\n  put()\n  begin\n    if self.puts < 2 then\n      self.n := self.n + 1;\n"
          "      self.puts := self.puts + 1\n    end\n  end\n\n")


def tla_model(text, calls, n0, env):
    """The model that the plugin reads: the body as a call record op, with or without the producer."""
    body = f"  @tla(calls=\"{calls}\")\n  body()\n  begin\n    {text}\n  end\n"
    return class_text((PUT_OP if env == "put" else "") + body).replace("{n0}", str(n0))


def use_model(cases):
    """The model that the shell runs: one operation per body, so that one run covers every body."""
    ops = PUT_OP
    for i, (_, text, *_rest) in enumerate(cases):
        ops += f"  b{i}()\n  begin\n    {text}\n  end\n"
    return class_text(ops).replace("{n0}", "0")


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
                        mpath, cpath], stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=600)
    return r.stdout + r.stderr


# ---------------------------------------------------------------- the projection
# A state of the USE model is the attributes of the object `s` and, for each call of `body`, one of three
# positions: not started (`Idle`), run to its end (`Done`) or blocked at the k-th await of the body in text
# order (`await_k`). A label that no await follows is no position: USE runs through it. The projection P of
# a state of the generated spec is the same tuple. A state where a call stands at any other pc has no
# counterpart in USE, so it is dropped from the comparison. Calls are interchangeable, so the positions are sorted.

def key(attrs, positions):
    return attrs + (tuple(sorted(positions)),)


def parse_tla_states(dot_text, awaits):
    states = set()
    for m in re.finditer(r'^-?\d+ \[label="((?:[^"\\]|\\.)*)"', dot_text, re.MULTILINE):
        label = m.group(1).replace('\\"', '"')
        if re.search(r"S = \{\}", label):
            continue
        vals = []
        for a in ATTRS:
            v = re.search(rf"S_{a} = \(Object_S_1 :> (\w+)\)", label)
            vals.append(None if v is None or v.group(1) == "Undef" else int(v.group(1)))
        pcs = re.search(r"S_body_pc = (?:<<(.*?)>>|\((.*?)\))", label)
        if pcs.group(1) is not None:
            positions = re.findall(r'"(\w+)"', pcs.group(1))
        else:
            positions = re.findall(r'\d+ :> "(\w+)"', pcs.group(2))
        if all(p in ("Idle", "Done") or p in awaits for p in positions):
            states.add(key(tuple(vals), [awaits.get(p, p) for p in positions]))
    return states


def await_guards(spec_path):
    """Names the pc of an await by its guard, as USE does in `blocked at await (<guard>)`. Each action
    `S_body_await_<k>` holds one guard, `S_n[self] > t`. The number k is the plugin's own naming and is not compared."""
    guards = {}
    with open(spec_path, encoding="utf-8") as fh:
        for line in fh:
            m = re.match(r"S_body_(await_\d+)\(r\) ==", line)
            if m:
                g = re.search(r"S_n\[self\] > (\d+)", line)
                guards[m.group(1)] = f"self.n > {g.group(1)}" if g else m.group(1)
    return guards


def tla_states(shell_home, tlc_jar, work, case, tag):
    """The projected states of TLC's graph for the spec that the plugin generates for the case."""
    name, text, guards, calls, n0, env = case
    folder = os.path.join(work, tag)
    os.makedirs(folder)
    out = os.path.join(folder, "out")
    transcript = run_use(shell_home, tla_model(text, calls, n0, env), f"tla {out}\n", folder, "gen")
    if not os.path.exists(os.path.join(out, "M.tla")):
        return None, "the plugin wrote no spec: " + " | ".join(x for x in transcript.splitlines() if "rror" in x)[:300]
    with open(os.path.join(out, "M.cfg"), encoding="utf-8") as fh:
        cfg = fh.read().replace("CHECK_DEADLOCK TRUE", "CHECK_DEADLOCK FALSE")
    with open(os.path.join(out, "M.cfg"), "w", encoding="utf-8") as fh:
        fh.write(cfg)
    awaits = await_guards(os.path.join(out, "M.tla"))
    dot = os.path.join(folder, "g.dot")
    proc = subprocess.run(["java", "-XX:+UseParallelGC", "-XX:TieredStopAtLevel=1", f"-Djava.io.tmpdir={folder}",
                           "-cp", tlc_jar, "tlc2.TLC", "-nowarning", "-workers", "1", "-metadir",
                           os.path.join(folder, "meta"), "-config", "M.cfg", "-dump", "dot", dot, "M"],
                          cwd=out, capture_output=True, text=True, check=False)
    if proc.returncode != 0 or not os.path.exists(dot):
        return None, "TLC failed: " + proc.stdout[-300:]
    with open(dot, encoding="utf-8") as fh:
        states = parse_tla_states(fh.read(), awaits)
    shutil.rmtree(folder)
    return states, None




# ---------------------------------------------------------------- USE's states
def replay(i, n0, cmds):
    lines = ["reset", "!new S('s')"] + ([f"!s.n := {n0}"] if n0 else [])
    for c in cmds:
        lines.append("!s.put()" if c == "put" else f"!s.b{i}()" if c == "start" else f"resume {c[1]}")
    return lines


def read_blocks(transcript):
    blocks, cur = {}, None
    for raw in transcript.splitlines():
        line = re.sub(r"^(use> )+", "", raw.rstrip())
        m = re.match(r"-> 'T (\d+)' : String", line)
        if m:
            cur = blocks.setdefault(int(m.group(1)), [])
        elif cur is not None and line:
            cur.append(line)
    return blocks


def observe(lines, guards, started):
    """The attributes and the position of every call, read from one replay's lines: the tuple, then the listing
    that a bare `resume` prints for the blocked calls."""
    at = next((j for j, x in enumerate(lines) if x.startswith("-> Tuple")), None)
    if at is None:
        return None, "unreadable: " + " | ".join(lines)
    tup = re.match(r"-> Tuple\{n=(.*?),x=(.*?),y=(.*?),puts=(.*?)\}", lines[at])
    attrs = tuple(None if v == "null" else int(v) for v in tup.groups())
    blocked = {}
    for x in lines[at + 1:]:
        m = re.match(r"Call (\d+) .* blocked at await \((.*)\)\.", x)
        if m:
            blocked[int(m.group(1))] = m.group(2)
    return (attrs, [blocked.get(k, "Done") for k in range(1, started + 1)]), None


def use_states(shell_home, cases, work):
    """Breadth-first search over the states of USE, one shell run per level. A node is the attributes and the
    position of every call. Its replay is the shortest command list that reached it. From each node, every
    next command is run: a new call, `put`, and `resume k` for each blocked call, also when its condition is false."""
    model = use_model(cases)
    seen = [dict() for _ in cases]
    errors = []
    frontier = []
    for i, c in enumerate(cases):
        seen[i][key((c[4], 0, 0, 0), ["Idle"] * c[3])] = None
        frontier.append((i, [], []))
    level = 0
    while frontier:
        tasks = []
        for i, cmds, positions in frontier:
            calls, env = cases[i][3], cases[i][5]
            options = ["start"] if len(positions) < calls else []
            options += ["put"] if env == "put" else []
            options += [("r", k + 1) for k, p in enumerate(positions) if p != "Done"]
            tasks += [(i, cmds + [o]) for o in options]
        lines = []
        for t, (i, cmds) in enumerate(tasks):
            lines += [f"?'T {t}'"] + replay(i, cases[i][4], cmds)
            lines += ["?Tuple{n = s.n, x = s.x, y = s.y, puts = s.puts}", "resume"]
        blocks = read_blocks(run_use(shell_home, model, "\n".join(lines) + "\n", work, f"use{level}"))
        frontier = []
        for t, (i, cmds) in enumerate(tasks):
            started = sum(1 for c in cmds if c == "start")
            obs, err = observe(blocks.get(t, []), cases[i][2], started)
            if err:
                errors.append((i, f"USE: {err}"))
                continue
            k = key(obs[0], obs[1] + ["Idle"] * (cases[i][3] - started))
            if k not in seen[i]:
                seen[i][k] = cmds
                frontier.append((i, cmds, obs[1]))
        level += 1
    return seen, errors


def describe(cmds):
    return "; ".join("put" if c == "put" else "call" if c == "start" else f"resume {c[1]}" for c in cmds) or "(none)"


def check_case(case, use_keys, tla_keys, use_paths):
    name, text, guards, calls, n0, env = case
    label = f"{name}/calls={calls}/n0={n0}/{env}"
    found = []
    for k in sorted(use_keys - tla_keys, key=str):
        found.append(f"{label}: USE reaches {k} (by {describe(use_paths[k] or [])}), TLC has no such state")
    for k in sorted(tla_keys - use_keys, key=str):
        found.append(f"{label}: TLC reaches {k}, USE has no such state")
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
    work = os.path.abspath(args.keep) if args.keep else tempfile.mkdtemp(prefix="labels-")
    os.makedirs(work, exist_ok=True)
    home = scratch_home(os.path.abspath(args.use_home), os.path.abspath(args.plugin_jar), work, "main")
    try:
        use, errors = use_states(home, cases, work)
        if errors:
            for i, e in errors[:5]:
                print(f"FAIL {cases[i][0]}: {e}")
            return 2

        def one(i):
            states, err = tla_states(home, os.path.abspath(args.tlc_jar), work, cases[i], f"c{i}")
            return i, states, err

        findings = []
        with ThreadPoolExecutor(max_workers=args.jobs) as pool:
            for i, states, err in pool.map(one, range(len(cases))):
                if err:
                    findings.append(f"{cases[i][0]}: {err}")
                else:
                    findings += check_case(cases[i], set(use[i]), states, use[i])
        total = sum(len(u) for u in use)
        if findings:
            print("\n".join(findings[:40]))
            print(f"FAIL {len(findings)} findings in {len(cases)} cases")
            return 1
        print(f"PASS {len(cases)} cases, {total} states in USE's graphs")
        return 0
    finally:
        shutil.rmtree(home, ignore_errors=True)
        if not args.keep:
            shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
