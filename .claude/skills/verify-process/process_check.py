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


def run_use(jar, home, workdir, cmds):
	with open(os.path.join(workdir, "model.use"), "w", newline="\n") as f:
		f.write(MODEL)
	with open(os.path.join(workdir, CMD_NAME), "w", newline="\n") as f:
		f.write("\n".join(cmds) + "\n")
	t0 = time.time()
	try:
		p = subprocess.run(["java", "-Djava.awt.headless=true", "-jar", jar, "-H=" + home, "-nogui", "-nr",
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
	workdir = keep or tempfile.mkdtemp(prefix="process-check-")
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
	n_sched = len(cases)
	scope_text = ", ".join("%s %d states over %d schedules of length %d" % (s, len(expected[s]),
		sum(1 for c in cases if c[0] == s), SCOPES[s][1]) for s in SCOPES)
	if findings:
		seen = set()
		uniq = [f for f in findings if not (f in seen or seen.add(f))]
		print("FAIL %d findings over %d schedules (%s)" % (len(uniq), n_sched, scope_text))
		for f in uniq[:40]:
			print("  " + f)
		if len(uniq) > 40:
			print("  ... %d more" % (len(uniq) - 40))
		return 1
	print("PASS %d schedules (%s) in one USE run of %d commands, %.0fs" % (n_sched, scope_text, len(cmds), secs))
	return 0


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
		print("no jar at %s; build it first" % a.jar, file=sys.stderr)
		return 2
	return check(os.path.abspath(a.jar), os.path.abspath(a.use_home), a.keep and os.path.abspath(a.keep))


if __name__ == "__main__":
	sys.exit(main())
