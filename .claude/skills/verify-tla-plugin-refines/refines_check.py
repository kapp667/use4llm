#!/usr/bin/env python3
"""Checks that TLC's verdict on `PROPERTY Refines` of the TLA+ the plugin generates is USE's own verdict.

Usage: python3 -I refines_check.py <USE home> <plugin jar> <tla2tools.jar> [--jobs N] [--keep DIR] [--only CASE]

For every refinement map of the grammar and every lock model of the scope, the check runs every schedule of
`step p1` and `step p2` through the real USE shell and records whether USE refuses a step with "does not refine
atomic". It runs the plugin's `tla -check` on the same model. The case passes when USE refuses some schedule exactly
when the plugin reports PROPERTY_VIOLATED Refines, and the refusal depth equals the length of TLC's trace. See
SKILL.md for the scope and the verdicts.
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
from typing import NamedTuple

# The refinement maps of the grammar: the lines `map Counter::<attr> = <expr>`. The identity has none.
MAPS = {
    "identity": [],
    "constant": ["Counter::free = true"],
    "self": ["Counter::free = self.n < 1"],
    "sum": ["Counter::free = self.n + self.m < 3"],
    "sum-int": ["Counter::n = self.n + self.m"],
    "hidden": ["Counter::n = 0", "Counter::m = 0", "Counter::free = true"],
}

# The process bodies. `locked` takes the lock with an await, `unlocked` is the same body without the lock.
BODIES = {
    "locked": ["Acq: await self.c.free;\n    self.c.free := false",
               "Read: t := self.c.n",
               "Write: self.c.n := t + 1;\n    self.c.m := self.c.m + 1",
               "Rel: self.c.free := true"],
    "unlocked": ["Read: t := self.c.n",
                 "Write: self.c.n := t + 1;\n    self.c.m := self.c.m + 1"],
}

# Cases whose TLC verdict the unit's spec fixes: (body, map) -> (distinct states or None, trace states or None).
ANCHORS = {("locked", "constant"): (17, None), ("locked", "identity"): (None, 2)}

VIOLATION = re.compile(r"Error: tla: PROPERTY_VIOLATED Refines after (\d+) steps")
REFUSAL = re.compile(r"Error: Step of (p\d) does not refine atomic")


class Case(NamedTuple):
    body: str
    map: str

    @property
    def name(self):
        return f"{self.body}/{self.map}"


def case_list(only=None):
    cases = [Case(b, m) for b in BODIES for m in MAPS]
    return [c for c in cases if only is None or c.name == only or c.body == only or c.map == only]


def model_text(case):
    steps = ";\n    ".join(f"label {s}" for s in BODIES[case.body])
    refine = "\nrefines atomic" + "".join(f"\n  map {line}" for line in MAPS[case.map]) + "\n"
    return f"""@tla(init="World::setup", invariants="every-state")
model M

@tla(objects="1")
class World
operations
  setup()
  begin
    declare c : Counter, p : Inc;
    c := new Counter;
    c.n := 0;
    c.m := 0;
    c.free := true;
    p := new Inc;
    p.c := c;
    p := new Inc;
    p.c := c
  end
end

@tla(objects="1")
class Counter
attributes
  n : Integer
  m : Integer
  free : Boolean
end

@tla(objects="2")
class Inc
attributes
  c : Counter
operations
  process run()
  begin
    declare t : Integer;
    {steps}
  end
end
{refine}"""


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


def run_use(home, model, cmds, folder, tag):
    """The shell's standard output and error as one stream. The script has no `exit` line."""
    mpath, cpath = os.path.join(folder, f"{tag}.use"), os.path.join(folder, f"{tag}.cmd")
    with open(mpath, "w", encoding="utf-8") as fh:
        fh.write(model)
    with open(cpath, "w", encoding="utf-8") as fh:
        fh.write(cmds)
    r = subprocess.run(["java", "-jar", os.path.join(home, "lib", "use-gui.jar"), f"-H={home}", "-nogui", "-nr",
                        mpath, cpath], cwd=folder, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                       stderr=subprocess.STDOUT, text=True, timeout=900)
    return r.stdout


def use_verdict(home, case, folder):
    """(depth, refusals, findings): the least position of a refused step over every schedule, and how many were refused."""
    n = len(BODIES[case.body])
    setup = ["!create c : Counter", "!c.n := 0", "!c.m := 0", "!c.free := true", "!create p1, p2 : Inc",
             "!p1.c := c", "!p2.c := c"]
    words = list(itertools.product(("p1", "p2"), repeat=2 * n))
    cmds = []
    for k, word in enumerate(words):
        cmds += ["reset"] + setup + [f"?'W{k}'"]
        for j, p in enumerate(word):
            cmds += [f"step {p}", f"?'S{j + 1}'"]
    out = run_use(home, model_text(case), "\n".join(cmds) + "\n", folder, "use")
    blocks = re.split(r"^-> 'W(\d+)' : String\s*$", out, flags=re.MULTILINE)
    if len(blocks) != 2 * len(words) + 1:
        return None, 0, [f"{case.name}: USE: unreadable transcript, {(len(blocks) - 1) // 2} of {len(words)} schedules: "
                         + " | ".join(out.splitlines()[:4])[:300]]
    findings, depth, refusals = [], None, 0
    for i in range(1, len(blocks), 2):
        k, done = int(blocks[i]), 0
        for line in blocks[i + 1].splitlines():
            m = re.fullmatch(r"-> 'S(\d+)' : String", line)
            if m:
                done = int(m.group(1))
            elif REFUSAL.match(line):
                refusals += 1
                depth = done + 1 if depth is None else min(depth, done + 1)
            elif line.startswith("Error:") and not re.fullmatch(r"Error: Process p\d (?:is done\.|is still blocked: .*)", line):
                findings.append(f"{case.name}: USE: schedule {k} {words[k]}: unexpected {line!r}")
    return depth, refusals, findings


def tla_verdict(home, tlc_jar, case, folder):
    """(verdict, depth, transcript): the plugin's `tla -check` on the case. verdict is NoError, Violated or Other."""
    out = os.path.join(folder, "out")
    transcript = run_use(home, model_text(case), f"tla -check -tlc {tlc_jar} {out}\n", folder, "gen")
    m = VIOLATION.search(transcript)
    if m:
        return "Violated", int(m.group(1)), transcript
    if any(x.startswith("Error:") for x in transcript.splitlines()):
        return "Other", None, transcript
    return "NoError", None, transcript


def tlc_counts(tlc_jar, folder):
    """The number of distinct states TLC finds on the generated spec, and the states of its error trace, if any."""
    out = os.path.join(folder, "out")
    p = subprocess.run(["java", "-XX:+UseParallelGC", "-XX:TieredStopAtLevel=1", f"-Djava.io.tmpdir={folder}", "-cp",
                        tlc_jar, "tlc2.TLC", "-nowarning", "-workers", "1", "-metadir", os.path.join(folder, "meta"),
                        "-config", "M.cfg", "M"], cwd=out, capture_output=True, text=True, check=False)
    distinct = re.search(r"(\d+) distinct states found", p.stdout)
    trace = len(re.findall(r"^State \d+:", p.stdout, re.MULTILINE))
    return (int(distinct.group(1)) if distinct else None), trace


def check_case(home, tlc_jar, case):
    folder = tempfile.mkdtemp(prefix="refines-case-", dir=os.path.dirname(home))
    try:
        depth, refusals, findings = use_verdict(home, case, folder)
        verdict, after, transcript = tla_verdict(home, tlc_jar, case, folder)
        if verdict == "Other":
            findings.append(f"{case.name}: the plugin failed: " + " | ".join(x for x in transcript.splitlines() if "rror" in x)[:300])
        elif not findings:
            if refusals and verdict != "Violated":
                findings.append(f"{case.name}: USE refuses {refusals} steps, the plugin reports no PROPERTY_VIOLATED Refines")
            elif not refusals and verdict == "Violated":
                findings.append(f"{case.name}: the plugin reports PROPERTY_VIOLATED Refines after {after} steps, USE refuses no step")
            elif refusals and depth != after:
                findings.append(f"{case.name}: USE first refuses step {depth} of a schedule, TLC's trace has {after} steps")
        distinct, trace = tlc_counts(tlc_jar, folder) if (case.body, case.map) in ANCHORS and not findings else (None, None)
        want = ANCHORS.get((case.body, case.map))
        if want and not findings:
            if want[0] is not None and distinct != want[0]:
                findings.append(f"{case.name}: TLC finds {distinct} distinct states, the judge finds {want[0]}")
            if want[1] is not None and trace != want[1]:
                findings.append(f"{case.name}: TLC's trace has {trace} states, the judge's has {want[1]}")
        return case, verdict, refusals, after, distinct, findings
    finally:
        shutil.rmtree(folder, ignore_errors=True)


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
    work = os.path.abspath(args.keep) if args.keep else tempfile.mkdtemp(prefix="refines-")
    os.makedirs(work, exist_ok=True)
    home = scratch_home(os.path.abspath(args.use_home), os.path.abspath(args.plugin_jar), work, "main")
    tlc = os.path.abspath(args.tlc_jar)
    try:
        findings, violated = [], 0
        with ThreadPoolExecutor(max_workers=args.jobs) as pool:
            for case, verdict, refusals, after, distinct, f in pool.map(lambda c: check_case(home, tlc, c), cases):
                findings += f
                violated += verdict == "Violated"
                what = f"violated after {after} steps" if verdict == "Violated" else f"NoError, {distinct} distinct states" if distinct else verdict
                print(f"{case.name}: USE refuses {refusals} steps over its schedules, the plugin says {what}")
        if findings:
            print("\n".join(findings[:40]))
            print(f"FAIL {len(findings)} findings in {len(cases)} cases")
            return 1
        print(f"PASS {len(cases)} cases, {violated} with a refused step and {len(cases) - violated} with none")
        return 0
    finally:
        shutil.rmtree(home, ignore_errors=True)
        if not args.keep:
            shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
