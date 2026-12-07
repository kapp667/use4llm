"""Check that `step p` in the real USE jar reaches exactly the states TLC reaches on two PlusCal processes.

Two scopes run in one USE run. Each has two processes p1 and p2 of one class on one counter c:
    race    Inc.run():    label Read: t := self.c.n; label Write: self.c.n := t + 1
    locked  Locked.run(): label Acq: await self.c.free; self.c.free := false; label Read: t := self.c.n;
                          label Write: self.c.n := t + 1; label Rel: self.c.free := true
Each body also copies its local t into the attribute tCopy at the end of every step, so the state shows each
process's own frame. The PlusCal probes Race.tla and Locked.tla next to this file are the same algorithms, with
TLC's reachable states in Race-states.txt (13) and Locked-states.txt (17).
A schedule is a word over {p1, p2} of length BOUND[scope] (4 for race, 8 for locked: the longest run of steps
that are not refused). Every word is run: for each, `reset`, the setup, then each `step pX` followed by `step`
(the listing gives each pc) and a query of n, free and tCopy. The state before the first step is read too.
A USE state is (n, t, pc[, free]) with pc `at label L` -> L, `blocked at await ...` -> the label of that await's
step, `is done` -> "Done". Three conditions:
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
"""

# scope: (class, probe, bound, setup lines after `!create c : Counter`, query, await condition -> label)
SCOPES = {
	"race": ("Inc", "Race", 4, ["!c.n := 0"],
		"?Tuple{n = c.n, t1 = p1.tCopy, t2 = p2.tCopy}", {}),
	"locked": ("Locked", "Locked", 8, ["!c.n := 0", "!c.free := true"],
		"?Tuple{n = c.n, t1 = p1.tCopy, t2 = p2.tCopy, free = c.free}", {"self.c.free": "Acq"}),
}


def tlc_states(probe):
	"""The probe's TLC states as tuples (n, t1, t2, pc1, pc2[, free]), from <probe>-states.txt."""
	states = set()
	with open(os.path.join(HERE, probe + "-states.txt")) as f:
		for line in f:
			m = re.fullmatch(r'n = (\S+) t = \[p1 \|-> (\S+), p2 \|-> (\S+)\] '
				r'pc = \[p1 \|-> "(\w+)", p2 \|-> "(\w+)"\](?: free = (\w+))?', line.strip())
			if not m:
				raise ValueError("unreadable TLC state in %s-states.txt: %s" % (probe, line.strip()))
			states.add(tuple(g.lower() for g in m.groups() if g is not None))
	return states


def build_commands():
	"""The command file, and per schedule (scope, word, index of each step command)."""
	cmds, cases = [], []
	for scope, (cls, _, bound, setup, query, _) in SCOPES.items():
		for word in itertools.product(PROCS, repeat=bound):
			cmds += ["reset", "!create c : Counter"] + setup + ["!create p1, p2 : " + cls,
				"!p1.c := c", "!p2.c := c", "!p1.tCopy := 0", "!p2.tCopy := 0", "step", query]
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


def use_state(listing, query, awaits):
	"""(n, t1, t2, pc1, pc2[, free]) from the output of `step` and of the query, or a string saying why not."""
	pcs = {}
	for line in listing:
		m = re.fullmatch(r"Process (\w+) (?:at label (\w+)|blocked at await (.+)|is (done))\.", line)
		if not m:
			return "unexpected listing line %r" % line
		pid, label, cond, done = m.groups()
		pcs[pid] = "done" if done else label.lower() if label else awaits.get(cond, "await " + cond)
	if sorted(pcs) != list(PROCS) or len(query) != 1 or not query[0].startswith("-> Tuple{"):
		return "unexpected output %r %r" % (listing, query)
	vals = dict(re.findall(r"(\w+)=(\w+)", query[0].split(" : ")[0]))
	keys = ["n", "t1", "t2"] + (["free"] if "free" in vals else [])
	state = [vals.get(k, "?").lower() for k in keys]
	return tuple(state[:3] + [pcs["p1"].lower(), pcs["p2"].lower()] + state[3:])


def check(jar, home, keep):
	try:
		expected = {s: tlc_states(SCOPES[s][1]) for s in SCOPES}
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
		awaits = SCOPES[scope][5]
		prev = None
		for i, at in enumerate(steps):
			listing, query = (outs[at + 1], outs[at + 2]) if i else (outs[at], outs[at + 1])
			st = use_state(listing, query, awaits)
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
		2 ** SCOPES[s][2], SCOPES[s][2]) for s in SCOPES)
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
