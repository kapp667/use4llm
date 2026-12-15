"""Check that `step p` in the real USE jar reaches exactly the states TLC reaches on two PlusCal processes.

Four scopes run in one USE run. Each has two processes p1 and p2 of one class, on one counter c or one lock l:
    race    Inc.run():    label Read: t := self.c.n; label Write: self.c.n := t + 1
    locked  Locked.run(): label Acq: await self.c.free; self.c.free := false; label Read: t := self.c.n;
                          label Write: self.c.n := t + 1; label Rel: self.c.free := true
    procrace Racer.run(): label Start: self.l.add(1), where Lock::add(k) is the procedure
                          label Read: t := self.n; label Write: self.n := t + k
    proc     Caller.run(): label Start: self.l.acquire(); label Crit: self.l.add(1); label Leave: self.l.release(),
                          with the procedures acquire (label Acq: await self.free; self.free := false), add and
                          release (label Rel: self.free := true) of one Lock l
Each body of race and locked also copies its local t into the attribute tCopy at the end of every step, so the
state shows each process's own frame. The PlusCal probes Race.tla, Locked.tla, ProcRace.tla and Proc.tla next to
this file are the same algorithms, with TLC's reachable states in <probe>-states.txt (13, 17, 19 and 39).
A third USE run checks the choices `either` and `with` against Choice.tla: see choice_check.
A fourth and a fifth USE run check p.oclIsEnabled() against TLC's ENABLED on Lock.tla and LockFail.tla: see enabled_check.
A sixth and a seventh USE run check that the postconditions of a procedure call and of the process call still hold after
an undone step or an oclIsEnabled() trial, against a Python oracle: see post_check.
A schedule is a word over {p1, p2}: every word of length BOUND[scope] (4 for race, 8 for locked, 6 for procrace:
the longest run of steps that are not refused), and for proc every word with 7 steps of each process. For each,
`reset`, the setup, then each `step pX` followed by `step` (the listing gives each pc) and a query of the shared
attributes and tCopy. The state before the first step is read too.
A USE state is (n, t1, t2, pc1, pc2[, free]) for race and locked, and (n, pc1, pc2, top1, top2[, free]) for
procrace and proc, with pc `at label L` -> L, `blocked at await ...` -> the label of that await's step,
`is done` -> "Done", and top the innermost `in C::op` of the listing (PlusCal's procedure on top of the stack,
"" when the listing names none). A TLC state is projected onto the same variables. Three conditions:
    extra    a state USE reaches is not a TLC state
    missing  a TLC state no schedule reaches in USE
    refused  a step that printed an error changed the state

    python3 -I process_check.py check [--jar J] [--use-home H] [--keep DIR]

Exit 0 and a PASS line when the state sets are equal and no refused step changed the state; exit 1 and a FAIL
list otherwise; exit 2 when USE could not be run or its transcript could not be read.
"""

import argparse
import itertools
import os
import re
import subprocess
import sys
import tempfile
import time

sys.dont_write_bytecode = True

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
DEFAULT_JAR = os.path.join(REPO, "use-gui", "target", "use-gui.jar")
CMD_NAME = "cmds.cmd"
RUN_TIMEOUT = 300
PROCS = ("p1", "p2")

MODEL = """model ProcessCheck

class Counter
attributes
  n : Integer
  free : Boolean
end

class Inc
attributes
  c : Counter
  tCopy : Integer
operations
  process run()
  begin
    declare t : Integer;
    label Read: t := self.c.n; self.tCopy := t;
    label Write: self.c.n := t + 1; self.tCopy := t
  end
end

class Locked
attributes
  c : Counter
  tCopy : Integer
operations
  process run()
  begin
    declare t : Integer;
    label Acq: await self.c.free;
    self.c.free := false;
    label Read: t := self.c.n; self.tCopy := t;
    label Write: self.c.n := t + 1; self.tCopy := t;
    label Rel: self.c.free := true; self.tCopy := t
  end
end

class Lock
attributes
  free : Boolean
  n : Integer
operations
  acquire()
  begin
    label Acq: await self.free;
    self.free := false
  end
  add(k : Integer)
  begin
    declare t : Integer;
    label Read: t := self.n;
    label Write: self.n := t + k
  end
  release()
  begin
    label Rel: self.free := true
  end
end

class Racer
attributes
  l : Lock
operations
  process run()
  begin
    label Start: self.l.add(1)
  end
end

class Caller
attributes
  l : Lock
operations
  process run()
  begin
    label Start: self.l.acquire();
    label Crit: self.l.add(1);
    label Leave: self.l.release()
  end
end
"""

COUNTER = ["!create c : Counter", "!c.n := 0", "!c.free := true"]
LOCK = ["!create l : Lock", "!l.n := 0", "!l.free := true"]


def frames(cls):
	return ["!create p1, p2 : " + cls, "!p1.c := c", "!p2.c := c", "!p1.tCopy := 0", "!p2.tCopy := 0"]


def callers(cls):
	return ["!create p1, p2 : " + cls, "!p1.l := l", "!p2.l := l"]


# scope: (probe, bound, every word (False: only the words with bound / 2 steps of each process), setup, query,
#         await condition -> label, whether the state holds the procedure on top of each stack)
SCOPES = {
	"race": ("Race", 4, True, COUNTER[:2] + frames("Inc"),
		"?Tuple{n = c.n, t1 = p1.tCopy, t2 = p2.tCopy}", {}, False),
	"locked": ("Locked", 8, True, COUNTER + frames("Locked"),
		"?Tuple{n = c.n, t1 = p1.tCopy, t2 = p2.tCopy, free = c.free}", {"self.c.free": "Acq"}, False),
	"procrace": ("ProcRace", 6, True, LOCK[:2] + callers("Racer"), "?Tuple{n = l.n}", {}, True),
	"proc": ("Proc", 14, False, LOCK + callers("Caller"), "?Tuple{n = l.n, free = l.free}",
		{"self.free": "Acq"}, True),
}


def proc_state(line):
	"""(n, pc1, pc2, top1, top2[, free]) of a TLC state of a probe with procedures, or None."""
	n, pc, stack = (re.search(r, line) for r in (r"\bn = (\d+)", r"\bpc = \[p1 \|-> \"(\w+)\", p2 \|-> \"(\w+)\"\]",
		r"\bstack = \[(.*?)\] k = "))
	if not (n and pc and stack):
		return None
	tops = [(re.findall(r'procedure \|-> "(\w+)"', part) or [""])[0] for part in stack.group(1).split("p2 |->")]
	free = re.search(r"\bfree = (\w+)", line)
	return tuple(x.lower() for x in [n.group(1), pc.group(1), pc.group(2)] + tops + ([free.group(1)] if free else []))


def tlc_states(probe, procedures):
	"""The probe's TLC states, projected as use_state projects a USE state, from <probe>-states.txt."""
	states = set()
	with open(os.path.join(HERE, probe + "-states.txt")) as f:
		for line in f:
			if procedures:
				st = proc_state(line.strip())
				if st is None or len(st) != 5 + ("free = " in line):
					raise ValueError("unreadable TLC state in %s-states.txt: %s" % (probe, line.strip()))
				states.add(st)
				continue
			m = re.fullmatch(r'n = (\S+) t = \[p1 \|-> (\S+), p2 \|-> (\S+)\] '
				r'pc = \[p1 \|-> "(\w+)", p2 \|-> "(\w+)"\](?: free = (\w+))?', line.strip())
			if not m:
				raise ValueError("unreadable TLC state in %s-states.txt: %s" % (probe, line.strip()))
			states.add(tuple(g.lower() for g in m.groups() if g is not None))
	return states


def build_commands():
	"""The command file, and per schedule (scope, word, index of each step command)."""
	cmds, cases = [], []
	for scope, (_, bound, every, setup, query, _, _) in SCOPES.items():
		for word in itertools.product(PROCS, repeat=bound):
			if not every and word.count("p1") * 2 != bound:
				continue
			cmds += ["reset"] + setup + ["step", query]
			steps = [len(cmds) - 2]
			for p in word:
				cmds += ["step " + p, "step", query]
				steps.append(len(cmds) - 3)
			cases.append((scope, word, steps))
	cmds.append("exit")
	return cmds, cases


def run_use(jar, home, workdir, cmds, model=MODEL):
	with open(os.path.join(workdir, "model.use"), "w", newline="\n") as f:
		f.write(model)
	with open(os.path.join(workdir, CMD_NAME), "w", newline="\n") as f:
		f.write("\n".join(cmds) + "\n")
	t0 = time.time()
	try:
		p = subprocess.run(["java", "-Djava.awt.headless=true", "-Djava.util.prefs.userRoot=" + workdir,
		"-Djava.io.tmpdir=" + workdir, "-jar", jar, "-H=" + home, "-nogui", "-nr",
			"model.use", CMD_NAME], cwd=workdir, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
			stderr=subprocess.STDOUT, text=True, timeout=RUN_TIMEOUT)
		out = p.stdout
	except subprocess.TimeoutExpired:
		return None, time.time() - t0
	with open(os.path.join(workdir, "transcript.txt"), "w", newline="\n") as f:
		f.write(out)
	return out, time.time() - t0


def answers(transcript, cmds):
	"""Output lines of each command, in order. Raises ValueError when the echoes do not match the commands."""
	prefix = CMD_NAME + "> "
	blocks = []
	for line in transcript.splitlines():
		if line.startswith("Picked up"):
			continue
		if line.startswith(prefix):
			blocks.append((line[len(prefix):], []))
		elif blocks:
			blocks[-1][1].append(line)
	if [b[0] for b in blocks] != cmds[:len(blocks)] or len(blocks) != len(cmds):
		raise ValueError("the commands USE echoed are not the commands sent (%d echoed, %d sent)"
			% (len(blocks), len(cmds)))
	return [b[1] for b in blocks]


def use_state(listing, query, awaits, procedures):
	"""(n, t1, t2, pc1, pc2[, free]), or with procedures (n, pc1, pc2, top1, top2[, free]), from the output of
	`step` and of the query, or a string saying why not."""
	pcs, tops = {}, {}
	for line in listing:
		m = re.fullmatch(r"Process (\w+) (?:at label (\w+)|blocked at await (.+?)|is (done))((?: in \w+::\w+)*)\.", line)
		if not m:
			return "unexpected listing line %r" % line
		pid, label, cond, done, inside = m.groups()
		pcs[pid] = "done" if done else label.lower() if label else awaits.get(cond, "await " + cond)
		tops[pid] = (re.findall(r"::(\w+)", inside) or [""])[0].lower()
		if inside and not procedures:
			return "unexpected procedure in listing line %r" % line
	if sorted(pcs) != list(PROCS) or len(query) != 1 or not query[0].startswith("-> Tuple{"):
		return "unexpected output %r %r" % (listing, query)
	vals = dict(re.findall(r"(\w+)=(\w+)", query[0].split(" : ")[0]))
	shared = [vals.get(k, "?").lower() for k in (["n"] if procedures else ["n", "t1", "t2"])]
	free = [vals.get("free", "?").lower()] if "free" in query[0] else []
	stacks = [tops["p1"], tops["p2"]] if procedures else []
	return tuple(shared + [pcs["p1"].lower(), pcs["p2"].lower()] + stacks + free)


def check(jar, home, keep):
	try:
		expected = {s: tlc_states(SCOPES[s][0], SCOPES[s][6]) for s in SCOPES}
	except (OSError, ValueError) as e:
		print("cannot read the TLC states: %s" % e)
		return 2
	cmds, cases = build_commands()
	workdir = keep
	os.makedirs(workdir, exist_ok=True)
	out, secs = run_use(jar, home, workdir, cmds)
	if out is None or "Process p1" not in out:
		print("USE did not start (see %s)" % os.path.join(workdir, "transcript.txt"))
		return 2
	try:
		outs = answers(out, cmds)
	except ValueError as e:
		print("cannot read the transcript: %s" % e)
		return 2
	reached = {s: set() for s in SCOPES}
	findings = []
	for scope, word, steps in cases:
		awaits, procedures = SCOPES[scope][5], SCOPES[scope][6]
		prev = None
		for i, at in enumerate(steps):
			listing, query = (outs[at + 1], outs[at + 2]) if i else (outs[at], outs[at + 1])
			st = use_state(listing, query, awaits, procedures)
			done = "%s %s" % (scope, "; ".join("step " + p for p in word[:i]) or "setup")
			if isinstance(st, str):
				findings.append("extra: after %s: %s" % (done, st))
				continue
			reached[scope].add(st)
			if st not in expected[scope]:
				findings.append("extra: after %s USE is in %s, not a TLC state" % (done, st))
			if i and outs[at][:1] and outs[at][0].startswith("Error") and st != prev:
				findings.append("refused: %s printed %r and changed %s to %s" % (done, outs[at][0], prev, st))
			prev = st
	for scope in SCOPES:
		for st in sorted(expected[scope] - reached[scope]):
			findings.append("missing: %s: TLC state %s is reached by no schedule" % (scope, st))
	try:
		ref_findings, ref_sched, ref_cmds, ref_text = refine_check(jar, home, keep)
	except (OSError, ValueError) as e:
		print("cannot run the refinement scopes: %s" % e)
		return 2
	findings += ref_findings
	try:
		ch_findings, ch_sched, ch_cmds, ch_text = choice_check(jar, home, keep)
	except (OSError, ValueError) as e:
		print("cannot run the choice scopes: %s" % e)
		return 2
	findings += ch_findings
	try:
		en_findings, en_sched, en_cmds, en_text = enabled_check(jar, home, keep)
	except (OSError, ValueError) as e:
		print("cannot run the enabled scope: %s" % e)
		return 2
	findings += en_findings
	try:
		po_findings, po_sched, po_cmds, po_text = post_check(jar, home, keep)
	except (OSError, ValueError) as e:
		print("cannot run the postcondition scopes: %s" % e)
		return 2
	findings += po_findings
	n_sched = len(cases)
	scope_text = ", ".join("%s %d states over %d schedules of length %d" % (s, len(expected[s]),
		sum(1 for c in cases if c[0] == s), SCOPES[s][1]) for s in SCOPES)
	if findings:
		seen = set()
		uniq = [f for f in findings if not (f in seen or seen.add(f))]
		print("FAIL %d findings over %d schedules (%s), %d schedules (%s), %d schedules (%s), %d schedules (%s) and %d schedules (%s)" % (
			len(uniq), n_sched, scope_text, ref_sched, ref_text, ch_sched, ch_text, en_sched, en_text, po_sched, po_text))
		for f in uniq[:40]:
			print("  " + f)
		if len(uniq) > 40:
			print("  ... %d more" % (len(uniq) - 40))
		return 1
	print("PASS %d schedules (%s) in one USE run of %d commands, %.0fs; refines atomic: %d schedules (%s) in one USE"
		" run of %d commands; either and with: %d schedules (%s) in one USE run of %d commands; oclIsEnabled: %d schedules"
		" (%s) in two USE runs of %d commands; postconditions after an undone step: %d schedules (%s) in two USE runs of %d"
		" commands" % (n_sched, scope_text, len(cmds), secs, ref_sched, ref_text, ref_cmds,
		ch_sched, ch_text, ch_cmds, en_sched, en_text, en_cmds, po_sched, po_text, po_cmds))
	return 0


# The refinement map `refines atomic`: a second model, one USE run. Each scope has two processes p1 and p2 that
# step on one object c, and a map onto the atomic reading (every process body run as one step, labels ignored).
REFINE_MODEL = """model RefinesCheck

class Counter
attributes
  n : Integer
  free : Boolean
end

class Gate
attributes
  n : Integer
  free : Boolean
end

class Tally
attributes
  n : Integer
  last : Inc
end

class LockR
attributes
  c : Counter
operations
  process run()
  begin
    declare t : Integer;
    label Acq: await self.c.free;
    self.c.free := false;
    label Read: t := self.c.n;
    label Write: self.c.n := t + 1;
    label Rel: self.c.free := true
  end
end

class LockW
attributes
  c : Gate
operations
  process run()
  begin
    declare t : Integer;
    label Acq: await self.c.free;
    self.c.free := false;
    label Read: t := self.c.n;
    label Write: self.c.n := t + 1;
    label Rel: self.c.free := true
  end
end

class Inc
attributes
  c : Tally
operations
  process run()
  begin
    declare t : Integer;
    label Read: t := self.c.n;
    label Write: self.c.n := t + 1;
    self.c.last := self
  end
end

refines atomic
  map Counter::free = true
"""

REFUSAL = ("Error: Step of %s does not refine atomic: the mapped value of c.%s goes from %s to %s, and no process "
	"body run atomically from the mapped state before the step gives the mapped state after it. "
	"The step of %s is undone.")


def lock_step(st, p):
	"""The concrete step of the lock body (Locked.tla) from st = {n, free, pc: {p: pc}, t: {p: t}}, or None when
	USE refuses it for another reason (a done process). A false await leaves the state as it is."""
	pc = st["pc"][p]
	s = {"n": st["n"], "free": st["free"], "pc": dict(st["pc"]), "t": dict(st["t"])}
	if pc == "done":
		return None
	if pc == "acq":
		if not st["free"]:
			return s
		s["free"], s["pc"][p] = False, "read"
	elif pc == "read":
		s["t"][p], s["pc"][p] = st["n"], "write"
	elif pc == "write":
		s["n"], s["pc"][p] = st["t"][p] + 1, "rel"
	else:
		s["free"], s["pc"][p] = True, "done"
	return s


def race_step(st, p):
	"""The concrete step of the race body with `last` (RaceLast.tla), as lock_step."""
	pc = st["pc"][p]
	s = {"n": st["n"], "last": st["last"], "pc": dict(st["pc"]), "t": dict(st["t"])}
	if pc == "done":
		return None
	if pc == "read":
		s["t"][p], s["pc"][p] = st["n"], "write"
	else:
		s["n"], s["last"], s["pc"][p] = st["t"][p] + 1, p, "done"
	return s


def lock_run(m, q):
	"""Run(q) of LockedAtomic.tla on a mapped state (n, free), or None when disabled."""
	return (m[0] + 1, True) if m[1] else None


def race_run(m, q):
	"""Run(q) of RaceAtomic.tla on a mapped state (n, last)."""
	return (m[0] + 1, q)


# scope: (step, map onto the abstract state, Run, second attribute, bound, TLC verdict of the probe: None when TLC
#         finds no error, else the schedule of its counterexample, whose last step violates the action property)
REFINE_SCOPES = {
	"lockright": (lock_step, lambda s: (s["n"], True), lock_run, "free", 8, None),
	"lockwrong": (lock_step, lambda s: (s["n"], s["free"]), lock_run, "free", 8, ("p1",)),
	"racelast": (race_step, lambda s: (s["n"], s["last"]), race_run, "last", 4, ("p1", "p2", "p1", "p2")),
}
REFINE_SETUP = {
	"lockright": ("Counter", "LockR", ["!c.free := true"]),
	"lockwrong": ("Gate", "LockW", ["!c.free := true"]),
	"racelast": ("Tally", "Inc", []),
}
REFINE_PROBES = {"lockright": "LockedRight", "lockwrong": "LockedWrong", "racelast": "RaceRefines"}


def refine_init(scope):
	st = {"n": 0, "pc": {p: "read" if scope == "racelast" else "acq" for p in PROCS}, "t": {p: None for p in PROCS}}
	st["last" if scope == "racelast" else "free"] = None if scope == "racelast" else True
	return st


def refine_oracle(scope, st, p):
	"""(state after, the error line USE must print or None) for `step p` from st."""
	step, absmap, run, attr = REFINE_SCOPES[scope][:4]
	after = step(st, p)
	if after is None:
		return st, "Error: Process %s is done." % p
	before_m, after_m = absmap(st), absmap(after)
	if before_m == after_m or any(run(before_m, q) == after_m for q in PROCS):
		return after, None
	names = sorted([("n", 0), (attr, 1)])
	name, k = next((a, k) for a, k in names if before_m[k] != after_m[k])
	show = lambda v: ("null" if v is None else str(v).lower())
	return st, REFUSAL % (p, name, show(before_m[k]), show(after_m[k]), p)


def refine_view(scope, st):
	attr = REFINE_SCOPES[scope][3]
	v = st[attr]
	return (str(st["n"]), "null" if v is None else str(v).lower(), st["pc"]["p1"], st["pc"]["p2"])


def build_refine_commands():
	cmds, cases = [], []
	for scope in REFINE_SCOPES:
		counter, cls, extra = REFINE_SETUP[scope]
		attr = REFINE_SCOPES[scope][3]
		query = "?Tuple{n = c.n, %s = c.%s}" % (attr, attr)
		setup = ["!create c : " + counter, "!c.n := 0"] + extra + ["!create p1, p2 : " + cls, "!p1.c := c", "!p2.c := c"]
		for word in itertools.product(PROCS, repeat=REFINE_SCOPES[scope][4]):
			cmds += ["reset"] + setup + ["step", query]
			steps = [len(cmds) - 2]
			for p in word:
				cmds += ["step " + p, "step", query]
				steps.append(len(cmds) - 3)
			cases.append((scope, word, steps))
	cmds.append("exit")
	return cmds, cases


def refine_view_use(listing, query, attr):
	pcs = {}
	for line in listing:
		m = re.fullmatch(r"Process (\w+) (?:at label (\w+)|blocked at await self\.c\.free|is (done))\.", line)
		if not m:
			return "unexpected listing line %r" % line
		pcs[m.group(1)] = "done" if m.group(3) else (m.group(2) or "Acq").lower()
	if sorted(pcs) != list(PROCS) or len(query) != 1 or not query[0].startswith("-> Tuple{"):
		return "unexpected output %r %r" % (listing, query)
	vals = dict(re.findall(r"(\w+)=(\w+)", query[0].split(" : ")[0]))
	return (vals.get("n", "?"), vals.get(attr, "?").lower(), pcs["p1"], pcs["p2"])


def refine_check(jar, home, keep):
	"""Findings of the refinement scopes, and a summary. Raises OSError or ValueError on an unusable run."""
	findings = []
	# The Python oracle must give TLC's verdict on each probe.
	for scope, (_, _, _, _, _, trace) in REFINE_SCOPES.items():
		st, refused = refine_init(scope), []
		for p in trace or ():
			st, err = refine_oracle(scope, st, p)
			refused.append(err is not None)
		if trace and refused != [False] * (len(trace) - 1) + [True]:
			findings.append("oracle: %s does not refuse exactly the last step of TLC's counterexample of %s.tla %s"
				% (scope, REFINE_PROBES[scope], trace))
	right = tlc_states("Locked", False)
	right = {(s[0], s[5], s[3], s[4]) for s in right}
	cmds, cases = build_refine_commands()
	workdir = os.path.join(keep, "refines")
	os.makedirs(workdir, exist_ok=True)
	out, _ = run_use(jar, home, workdir, cmds, REFINE_MODEL)
	if out is None or "Process p1" not in out:
		raise OSError("USE did not start on the refinement model (see %s)" % os.path.join(workdir, "transcript.txt"))
	outs = answers(out, cmds)
	reached, accepted, refused = {s: set() for s in REFINE_SCOPES}, {s: set() for s in REFINE_SCOPES}, {s: set() for s in REFINE_SCOPES}
	for scope, word, steps in cases:
		attr = REFINE_SCOPES[scope][3]
		st = refine_init(scope)
		for i, at in enumerate(steps):
			listing, query = (outs[at + 1], outs[at + 2]) if i else (outs[at], outs[at + 1])
			done = "%s %s" % (scope, "; ".join("step " + p for p in word[:i]) or "setup")
			err = None
			if i:
				before = refine_view(scope, st)
				st, err = refine_oracle(scope, st, word[i - 1])
				got = [l for l in outs[at] if l.startswith("Error")]
				if err and "refine" in err:
					refused[scope].add((before, word[i - 1]))
				if (got[:1] or [None])[0] != err and not (err is None and got and "still blocked" in got[0]):
					findings.append("step: after %s USE printed %r, the oracle %r" % (done, got[:1], err))
				elif err is None and before != refine_view(scope, st):
					accepted[scope].add((before, word[i - 1]))
			view = refine_view_use(listing, query, attr)
			reached[scope].add(view)
			if view != refine_view(scope, st):
				findings.append("state: after %s USE is in %s, the oracle in %s" % (done, view, refine_view(scope, st)))
	if reached["lockright"] != right:
		findings.append("lockright: the states USE reaches and TLC's states of Locked.tla, projected on (n, free, pc1,"
			" pc2), differ in %s" % sorted(reached["lockright"] ^ right))
	if refused["lockright"]:
		findings.append("lockright: %d steps refused, TLC finds no error in LockedRight.tla" % len(refused["lockright"]))
	summary = ", ".join("%s %d steps accepted, %d refused over %d schedules of length %d" % (s, len(accepted[s]),
		len(refused[s]), sum(1 for c in cases if c[0] == s), REFINE_SCOPES[s][4]) for s in REFINE_SCOPES)
	return findings, len(cases), len(cmds), summary


# The PlusCal choice statements `either` and `with`: a third model, one USE run. Two processes w1 and w2 share a
# Pool p and run one step, the step A of Choice.tla:
#     label A: either await x > 0; x := x - 1 | x := x + 2 end; with v in free - held do held := held->including(v) end
# `step wX c1 c2` names the branch of the either and the element of the with range. A schedule is a word of two
# steps over {w1, w2} with every pair of choices in {1, 2} for each step, so every successor of every reachable
# state is tried. A choice that is out of range, a false await in the chosen branch, an empty range and a step of a
# done process are refused. The oracle is TLC's states of Choice.tla, with Free = {1, 2} (Choice.cfg) and
# Free = {1} (ChoiceOne.cfg), in Choice-states.txt and ChoiceOne-states.txt.
CHOICE_MODEL = """model ChoiceCheck

class Pool
attributes
  x : Integer
  free : Set(Integer)
  held : Set(Integer)
end

class Worker
attributes
  p : Pool
operations
  process run()
  begin
    label A: either await self.p.x > 0; self.p.x := self.p.x - 1 | self.p.x := self.p.x + 2 end;
    with v in self.p.free - self.p.held do self.p.held := self.p.held->including(v) end
  end
end
"""

CHOICE_PROCS = ("w1", "w2")
CHOICE_SCOPES = {"choice": ("Choice", "Set{1, 2}"), "choiceone": ("ChoiceOne", "Set{1}")}
CHOICE_QUERY = "?Tuple{x = p.x, held = p.held}"


def choice_tlc_states(probe):
	"""(x, held, pc1, pc2) of each TLC state in <probe>-states.txt, held as sorted comma-joined elements."""
	states = set()
	with open(os.path.join(HERE, probe + "-states.txt")) as f:
		for line in f:
			m = re.fullmatch(r'held = \{([\d, ]*)\} x = (-?\d+) pc = <<"(\w+)", "(\w+)">>', line.strip())
			if not m:
				raise ValueError("unreadable TLC state in %s-states.txt: %s" % (probe, line.strip()))
			held = ",".join(sorted(e.strip() for e in m.group(1).split(",") if e.strip()))
			states.add((m.group(2), held, m.group(3).lower(), m.group(4).lower()))
	return states


def choice_state(listing, query):
	"""(x, held, pc1, pc2) from the output of `step` and of the query, or a string saying why not."""
	pcs = {}
	for line in listing:
		m = re.fullmatch(r"Process (w\d) (?:at label (\w+)|is (done))\.", line)
		if not m:
			return "unexpected listing line %r" % line
		pcs[m.group(1)] = (m.group(2) or m.group(3)).lower()
	m = len(query) == 1 and re.match(r"-> Tuple\{x=(-?\d+),held=Set\{([\d,]*)\}\}", query[0])
	if sorted(pcs) != list(CHOICE_PROCS) or not m:
		return "unexpected output %r %r" % (listing, query)
	held = ",".join(sorted(e for e in m.group(2).split(",") if e))
	return (m.group(1), held, pcs["w1"], pcs["w2"])


def build_choice_commands():
	cmds, cases = [], []
	steps = ["step %s %d %d" % (w, a, b) for w in CHOICE_PROCS for a in (1, 2) for b in (1, 2)]
	for scope, (_, free) in CHOICE_SCOPES.items():
		setup = ["!create p : Pool", "!p.x := 0", "!p.free := " + free, "!p.held := Set{}",
			"!create w1, w2 : Worker", "!w1.p := p", "!w2.p := p"]
		for word in itertools.product(steps, repeat=2):
			cmds += ["reset"] + setup + ["step", CHOICE_QUERY]
			at = [len(cmds) - 2]
			for s in word:
				cmds += [s, "step", CHOICE_QUERY]
				at.append(len(cmds) - 3)
			cases.append((scope, word, at))
	cmds.append("exit")
	return cmds, cases


def choice_check(jar, home, keep):
	"""Findings, number of schedules and of commands, and a summary of the choice scopes."""
	expected = {s: choice_tlc_states(CHOICE_SCOPES[s][0]) for s in CHOICE_SCOPES}
	cmds, cases = build_choice_commands()
	workdir = os.path.join(keep, "choice")
	os.makedirs(workdir, exist_ok=True)
	out, _ = run_use(jar, home, workdir, cmds, CHOICE_MODEL)
	if out is None or "Process w1" not in out:
		raise ValueError("USE did not start on the choice model (see %s)" % os.path.join(workdir, "transcript.txt"))
	outs = answers(out, cmds)
	reached = {s: set() for s in CHOICE_SCOPES}
	findings, refused = [], {s: 0 for s in CHOICE_SCOPES}
	for scope, word, at in cases:
		prev = None
		for i, k in enumerate(at):
			listing, query = (outs[k + 1], outs[k + 2]) if i else (outs[k], outs[k + 1])
			st = choice_state(listing, query)
			done = "%s %s" % (scope, "; ".join(word[:i]) or "setup")
			if isinstance(st, str):
				findings.append("extra: after %s: %s" % (done, st))
				continue
			reached[scope].add(st)
			if st not in expected[scope]:
				findings.append("extra: after %s USE is in %s, not a TLC state" % (done, st))
			if i and outs[k][:1] and outs[k][0].startswith("Error"):
				refused[scope] += 1
				if st != prev:
					findings.append("refused: %s printed %r and changed %s to %s" % (done, outs[k][0], prev, st))
			prev = st
	for scope in CHOICE_SCOPES:
		for st in sorted(expected[scope] - reached[scope]):
			findings.append("missing: %s: TLC state %s is reached by no schedule" % (scope, st))
	summary = ", ".join("%s %d states over %d schedules of 2 steps, %d steps refused" % (s, len(expected[s]),
		sum(1 for c in cases if c[0] == s), refused[s]) for s in CHOICE_SCOPES)
	return findings, len(cases), len(cmds), summary

# TLA+'s ENABLED as p.oclIsEnabled(): a fourth model, one USE run. Two processes p1 and p2 share one Lock l, as in
# the PlusCal probe Lock.tla, whose invariant Show prints each TLC state with ENABLED W("p1") and ENABLED W("p2").
ENABLED_MODEL = """model EnabledCheck

class Lock
attributes
  free : Boolean
  n : Integer
end

class W
attributes
  l : Lock
operations
  process run()
  begin
    label Acq: await self.l.free;
    self.l.free := false;
    label Crit: either await self.l.n = 0; with v in Set{5, 7, 9} do await v > 8; self.l.n := v end | await self.l.n = 1; self.l.n := 0 end;
    label Rel: self.l.free := true
  end
end
"""

ENABLED_SETUP = ["!create l : Lock", "!l.free := true", "!l.n := 0", "!create p1, p2 : W", "!p1.l := l", "!p2.l := l"]
ENABLED_QUERY = "?Tuple{p1 = p1.oclIsEnabled(), p2 = p2.oclIsEnabled(), n = l.n, free = l.free}"
ENABLED_STEPS = ["step p1", "step p1 1 3", "step p2", "step p2 1 3"]
ENABLED_BOUND = 6

# The same toy where step Rel fails: it assigns through the link `other`, which is never set, as in the probe
# LockFail.tla. USE undoes a failing step, so oclIsEnabled() must be false there, as TLC's ENABLED is.
FAIL_MODEL = ENABLED_MODEL.replace("  l : Lock\noperations", "  l : Lock\n  other : Lock\noperations").replace(
	"label Rel: self.l.free := true", "label Rel: self.other.free := true")
# scope: (model, TLC states, bound). Three steps take a process to Rel, so 4 tries every failing Rel.
ENABLED_SCOPES = {"enabled": (ENABLED_MODEL, "Lock-states.txt", ENABLED_BOUND),
	"enabledfail": (FAIL_MODEL, "LockFail-states.txt", 4)}


def enabled_tlc_states(name):
	"""{(pc1, pc2, n, free): (enabled1, enabled2)} from the file name, TLC's Show line of each state."""
	states = {}
	with open(os.path.join(HERE, name)) as f:
		for line in f:
			m = re.fullmatch(r'<<"(\w+)", "(\w+)", (-?\d+), (TRUE|FALSE), (TRUE|FALSE), (TRUE|FALSE)>>', line.strip())
			if not m:
				raise ValueError("unreadable TLC state in %s: %s" % (name, line.strip()))
			g = [x.lower() for x in m.groups()]
			states[(g[0], g[1], g[2], g[3])] = (g[4], g[5])
	return states


def enabled_state(listing, query):
	"""((pc1, pc2, n, free), (enabled1, enabled2)) from the output of `step` and of the query, or why not."""
	pcs = {}
	for line in listing:
		m = re.fullmatch(r"Process (p\d) (?:at label (\w+)|blocked at await self\.l\.(free)|is (done))\.", line)
		if not m:
			return "unexpected listing line %r" % line
		pcs[m.group(1)] = (m.group(2) or ("acq" if m.group(3) else m.group(4))).lower()
	m = len(query) == 1 and re.fullmatch(r"-> Tuple\{p1=(true|false),p2=(true|false),n=(-?\d+),free=(true|false)\} : "
		r"Tuple\(p1:Boolean,p2:Boolean,n:Integer,free:Boolean\)", query[0])
	if sorted(pcs) != list(PROCS) or not m:
		return "unexpected output %r %r" % (listing, query)
	return (pcs["p1"], pcs["p2"], m.group(3), m.group(4)), (m.group(1), m.group(2))


def build_enabled_commands(bound):
	cmds, cases = [], []
	for word in itertools.product(ENABLED_STEPS, repeat=bound):
		cmds += ["reset"] + ENABLED_SETUP + ["step", ENABLED_QUERY, "step"]
		at = [len(cmds) - 3]
		for s in word:
			cmds += [s, "step", ENABLED_QUERY, "step"]
			at.append(len(cmds) - 3)
		cases.append((word, at))
	cmds.append("exit")
	return cmds, cases


def enabled_check(jar, home, keep):
	"""Findings, number of schedules and of commands, and a summary of the oclIsEnabled scopes, one USE run each."""
	findings, n_cases, n_cmds, texts = [], 0, 0, []
	for scope, (model, states, bound) in ENABLED_SCOPES.items():
		f, c, m, t = enabled_scope(jar, home, keep, scope, model, states, bound)
		findings += f
		n_cases += c
		n_cmds += m
		texts.append(t)
	return findings, n_cases, n_cmds, ", ".join(texts)


def enabled_scope(jar, home, keep, scope, model, states, bound):
	expected = enabled_tlc_states(states)
	cmds, cases = build_enabled_commands(bound)
	workdir = os.path.join(keep, scope)
	os.makedirs(workdir, exist_ok=True)
	out, _ = run_use(jar, home, workdir, cmds, model)
	if out is None or "Process p1" not in out:
		raise ValueError("USE did not start on the %s model (see %s)" % (scope, os.path.join(workdir, "transcript.txt")))
	outs = answers(out, cmds)
	reached, findings, refused = set(), [], 0
	for word, at in cases:
		prev = None
		for i, k in enumerate(at):
			listing, query, after = outs[k], outs[k + 1], outs[k + 2]
			done = "%s %s" % (scope, "; ".join(word[:i]) or "setup")
			got = enabled_state(listing, query)
			if isinstance(got, str):
				findings.append("extra: after %s: %s" % (done, got))
				continue
			st, en = got
			reached.add(st)
			if after != listing:
				findings.append("moved: after %s the query changed the listing %r to %r" % (done, listing, after))
			if st not in expected:
				findings.append("extra: after %s USE is in %s, not a TLC state" % (done, st))
			elif en != expected[st]:
				findings.append("%s: after %s USE is in %s with oclIsEnabled() %s, TLC's ENABLED is %s" % (scope, done,
					st, en, expected[st]))
			if i and outs[k - 1][:1] and outs[k - 1][0].startswith("Error"):
				refused += 1
				if st != prev:
					findings.append("refused: %s printed %r and changed %s to %s" % (done, outs[k - 1][0], prev, st))
			prev = st
	for st in sorted(set(expected) - reached):
		findings.append("missing: %s: TLC state %s is reached by no schedule" % (scope, st))
	summary = "%s %d states over %d schedules of length %d, %d steps refused" % (scope, len(expected), len(cases),
		bound, refused)
	return findings, len(cases), len(cmds), summary


# Postconditions after a step that was undone: a fifth model, one USE run, judged by a Python oracle (no PlusCal
# probe has postconditions). The procedure `bump` and the process `run` both have one. A step that fails at an
# assert is undone, and so is a step the `oclIsEnabled()` trial runs, so the next step must check the same
# postconditions as if the failed attempt never happened.
POST_MODEL = """model PostCheck

class Q
attributes
  n : Integer
  d : Integer
  m : Integer
operations
  bump()
  begin
    label P: self.n := self.n + 5; assert self.d > 0; self.m := self.m + 1
  end
  post Small: self.n < 5
  process run()
  begin
    label B: self.bump();
    label C: self.m := self.m + 10; assert self.d > 0;
    label D: self.m := self.m + 100
  end
  post Few: self.m < 50
end
"""

# scope: (n, d, m at the start, bound). From n = -10 the call of bump keeps Small and the end of run breaks Few.
# From n = 0 and d = 0, bump fails at its assert, and once d is 1 it breaks Small.
POST_SCOPES = {"postproc": ((-10, 1, 0), 7), "postproc_bump": ((0, 0, 0), 6)}
POST_ACTIONS = ["step p", "!p.d := 1 - p.d", "?p.oclIsEnabled()"]
POST_QUERY = "?Tuple{n = p.n, d = p.d, m = p.m}"
POST_LABELS = ["B", "P", "C", "D", "done"]


def post_fail(st, act):
	"""(new state, expected first line when USE pauses or None, expected lines after `c`) of one action."""
	pc, n, d, m = st
	if act == "!p.d := 1 - p.d":
		return (pc, n, 1 - d, m), None, []
	step = act == "step p"
	if pc == "done":
		return st, None, ["Error: Process p is done."] if step else ["-> false : Boolean"]
	new, err, pause = (pc, n, d, m), None, None
	if pc == "B":
		new = ("P", n, d, m)
	elif pc == "P":
		if d <= 0:
			err = "Error: Assertion `(self.d > 0)' is false. The step of p is undone."
		elif n + 5 >= 5:
			pause = ("Q::bump", "Error: postcondition false in operation call `Q::bump(self:p)'. The step of p is undone.")
		else:
			new = ("C", n + 5, d, m + 1)
	elif pc == "C":
		if d <= 0:
			err = "Error: Assertion `(self.d > 0)' is false. The step of p is undone."
		else:
			new = ("D", n, d, m + 10)
	elif m + 100 >= 50:
		pause = ("Q::run", "Error: postcondition false in operation call `Q::run(self:p)'.")
	else:
		new = ("done", n, d, m + 100)
	failed = err is not None or pause is not None
	if step:
		ok = ["Process p %s." % ("is done" if new[0] == "done" else "at label %s%s" % (new[0], " in Q::bump" if new[0] == "P" else ""))]
		return (st if failed else new), pause[0] if pause else None, [err or pause[1]] if failed else ok
	return st, pause[0] if pause else None, ["-> %s : Boolean" % str(not failed).lower()]


def post_listing(line):
	m = re.fullmatch(r"Process p (?:at label (\w+)(?: in Q::bump)?|is (done))\.", line)
	return (m.group(1) or m.group(2)) if m else None


def build_post_commands(start, bound):
	cmds, cases = [], []
	setup = ["!create p : Q", "!p.n := %d" % start[0], "!p.d := %d" % start[1], "!p.m := %d" % start[2]]
	for word in itertools.product(POST_ACTIONS, repeat=bound):
		cmds += ["reset"] + setup + ["step", POST_QUERY]
		at = [len(cmds) - 2]
		for a in word:
			cmds += [a, "c", "step", POST_QUERY]
			at.append(len(cmds) - 4)
		cases.append((word, at))
	cmds.append("exit")
	return cmds, cases


def post_check(jar, home, keep):
	"""Findings, number of schedules and of commands, and a summary of the postcondition scopes."""
	findings, n_cases, n_cmds, texts = [], 0, 0, []
	for scope, (start, bound) in POST_SCOPES.items():
		cmds, cases = build_post_commands(start, bound)
		workdir = os.path.join(keep, scope)
		os.makedirs(workdir, exist_ok=True)
		out, _ = run_use(jar, home, workdir, cmds, POST_MODEL)
		if out is None or "Process p" not in out:
			raise ValueError("USE did not start on the %s model (see %s)" % (scope, os.path.join(workdir, "transcript.txt")))
		outs = answers(out, cmds)
		paused = 0
		for word, at in cases:
			st = ("B",) + start
			for i, k in enumerate(at):
				done = "%s %s" % (scope, "; ".join(word[:i]) or "setup")
				if i:
					st, pause, want = post_fail(st, word[i - 1])
					act, after_c = outs[k], outs[k + 1]
					if pause:
						paused += 1
						head = "[Error] 1 postcondition in operation call `%s(self:p)' does not hold:" % pause
						got = [] if not act or act[0] != head else after_c
						if got != want:
							findings.append("post: after %s then %s USE printed %r then %r, the oracle expects the pause of %s"
								" then %r" % (done, word[i - 1], act[:1], after_c, pause, want))
					elif act != want or after_c != ["Error: Unknown command `c'. Try `help'."]:
						findings.append("post: after %s then %s USE printed %r then %r, the oracle expects %r" % (done,
							word[i - 1], act, after_c, want))
					listing, query = outs[k + 2], outs[k + 3]
				else:
					listing, query = outs[k], outs[k + 1]
				shown = (post_listing(listing[0]) if len(listing) == 1 else None, query[0].split(" : ")[0] if query else None)
				pc, n, d, m = st
				want_q = "-> Tuple{n=%d,d=%d,m=%d}" % (n, d, m)
				if shown != (pc, want_q):
					findings.append("state: after %s USE is in %r, the oracle in %r" % (done, shown, (pc, want_q)))
					break
		texts.append("%s %d schedules of length %d, %d pauses" % (scope, len(cases), bound, paused))
		n_cases += len(cases)
		n_cmds += len(cmds)
	return findings, n_cases, n_cmds, ", ".join(texts)


def main():
	ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
	sub = ap.add_subparsers(dest="cmd", required=True)
	c = sub.add_parser("check")
	c.add_argument("--jar", default=DEFAULT_JAR)
	c.add_argument("--use-home", default=os.environ.get("USE_HOME"))
	c.add_argument("--keep", help="keep model.use, cmds.cmd and transcript.txt in this folder")
	a = ap.parse_args()
	if not a.use_home or not os.path.isfile(os.path.join(a.use_home, "etc", "use.properties")):
		print("set USE_HOME or pass --use-home: a USE 7.5.0 folder with etc/use.properties", file=sys.stderr)
		return 2
	if not os.path.isfile(a.jar):
		print("missing input: %s" % a.jar, file=sys.stderr)
		return 2
	if a.keep:
		return check(os.path.abspath(a.jar), os.path.abspath(a.use_home), os.path.abspath(a.keep))
	# Without --keep, the work folder goes when the check ends, so that no run leaves files behind.
	with tempfile.TemporaryDirectory(prefix="process-check-") as work:
		return check(os.path.abspath(a.jar), os.path.abspath(a.use_home), work)


if __name__ == "__main__":
	sys.exit(main())
