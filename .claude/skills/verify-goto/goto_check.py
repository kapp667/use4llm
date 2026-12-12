"""Check the SOIL statement `goto L` in the real USE jar over a small, fully enumerated scope.

A body is 2 or 3 labelled assignments `label Li: self.n := self.n + d_i`, each optionally followed by
`if self.n < k then goto Lj end` (k in 0..3, j any label of the body, so a jump goes forward, backward or to
its own label). The body starts with `self.n := s` for s in 0..2. Two kinds of body are generated:
    2 statements, d_i in {0,1}: 4 * 9 * 9 = 324 bodies; a case that runs past STEP_BOUND assignments
                                in the Python interpreter is a runaway and is not sent to USE
    3 statements, d_i = 1:      13 ** 3 = 2197 bodies, all terminate (n grows at every step)
Each body is written twice as an operation of one class: `gN` with labels and gotos, and `wN` with the same
control flow as a state machine of `while` and `if` (a local `pc` names the next label). One run of the USE
shell reads one command file: for each case `!c.gN(s)`, `?c.n`, `!c.wN(s)`, `?c.n`. The check compares the
final n of the goto body with a Python interpreter of the body and with the while body:
    value   the goto body ends with the n the interpreter computes
    twin    the goto body and the while body end with the same n
    error   a call that prints anything, or a query that prints no value, is a finding

    python3 -I goto_check.py check [--jar J] [--use-home H] [--keep DIR]

Exit 0 and a PASS line when every case agrees; exit 1 and a FAIL list otherwise; exit 2 when USE could not
be run or its transcript could not be read.
"""

import argparse
import itertools
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time

sys.dont_write_bytecode = True

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
DEFAULT_JAR = os.path.join(REPO, "use-gui", "target", "use-gui.jar")
CMD_NAME = "cmds.cmd"
STARTS = range(3)
KS = range(4)
STEP_BOUND = 40
RUN_TIMEOUT = 120  # the run takes seconds; a body that never ends is a finding, not a hang


def conditions(m):
	"""None, or (k, target label index) for each statement of an m-statement body."""
	return [None] + [(k, j) for k in KS for j in range(m)]


def build_bodies():
	"""A body is a list of (d, cond) pairs, one per statement."""
	bodies = []
	for m, ds in ((2, list(itertools.product((0, 1), repeat=2))), (3, [(1, 1, 1)])):
		for d in ds:
			for conds in itertools.product(conditions(m), repeat=m):
				bodies.append(list(zip(d, conds)))
	return bodies


def interpret(body, s):
	"""Final n of the body started at n = s, or None when it runs past STEP_BOUND assignments."""
	n, pc, steps = s, 0, 0
	while pc < len(body):
		d, cond = body[pc]
		n += d
		steps += 1
		if steps > STEP_BOUND:
			return None
		pc = cond[1] if cond and n < cond[0] else pc + 1
	return n


def goto_op(i, body):
	parts = ["self.n := s"]
	for pos, (d, cond) in enumerate(body):
		parts.append("label L%d: self.n := self.n + %d" % (pos, d))
		if cond:
			parts.append("if self.n < %d then goto L%d end" % cond)
	return "  g%d(s : Integer)\n  begin\n    %s\n  end\n" % (i, ";\n    ".join(parts))


def while_op(i, body):
	m = len(body)
	arms = []
	for pos, (d, cond) in enumerate(body):
		arm = "self.n := self.n + %d; pc := %d" % (d, pos + 1)
		if cond:
			arm += "; if self.n < %d then pc := %d end" % cond
		arms.append("if pc = %d then %s end" % (pos, arm))
	return ("  w%d(s : Integer)\n  begin\n    declare pc : Integer;\n    self.n := s;\n    pc := 0;\n"
		"    while pc < %d do\n      %s\n    end\n  end\n" % (i, m, ";\n      ".join(arms)))


def build_model(bodies, runnable):
	out = ["model GotoCheck\n\nclass C\nattributes\n  n : Integer\noperations\n"]
	for i in runnable:
		out.append(goto_op(i, bodies[i]))
		out.append(while_op(i, bodies[i]))
	out.append("end\n")
	return "".join(out)


def build_cases(bodies):
	"""Runnable cases (body index, start, expected n) and the number of runaway cases left out."""
	cases, runaway = [], 0
	for i, body in enumerate(bodies):
		for s in STARTS:
			want = interpret(body, s)
			if want is None:
				runaway += 1
			else:
				cases.append((i, s, want))
	return cases, runaway


def build_commands(cases):
	cmds = ["!create c : C"]
	for i, s, _ in cases:
		cmds += ["!c.g%d(%d)" % (i, s), "?c.n", "!c.w%d(%d)" % (i, s), "?c.n"]
	cmds.append("exit")
	return cmds


def run_use(jar, home, workdir, model, cmds):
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
	except subprocess.TimeoutExpired as e:
		out = None
		with open(os.path.join(workdir, "transcript.txt"), "wb") as f:
			f.write(e.stdout or b"")
		return out, time.time() - t0
	with open(os.path.join(workdir, "transcript.txt"), "w", newline="\n") as f:
		f.write(out)
	return out, time.time() - t0


def answers(transcript, cmds):
	"""Output lines of each command, in order. Raises ValueError when the echoes do not match the commands."""
	prefix = CMD_NAME + "> "
	blocks = []
	for line in transcript.splitlines():
		if line.startswith(prefix):
			blocks.append((line[len(prefix):], []))
		elif blocks:
			blocks[-1][1].append(line)
	if [b[0] for b in blocks] != cmds:
		raise ValueError("the commands USE echoed are not the commands sent (%d echoed, %d sent)"
			% (len(blocks), len(cmds)))
	return [b[1] for b in blocks]


def value_of(lines):
	if len(lines) == 1:
		m = re.fullmatch(r"-> (-?\d+) : Integer", lines[0])
		if m:
			return int(m.group(1))
	return None


def check(jar, home, keep):
	bodies = build_bodies()
	cases, runaway = build_cases(bodies)
	runnable = sorted({i for i, _, _ in cases})
	cmds = build_commands(cases)
	workdir = keep or tempfile.mkdtemp(prefix="verify-goto-")
	os.makedirs(workdir, exist_ok=True)
	transcript, seconds = run_use(jar, home, workdir, build_model(bodies, runnable), cmds)
	if transcript is None:
		print("FAIL USE did not finish in %ds: a goto body ran without end (see %s/transcript.txt)"
			% (RUN_TIMEOUT, workdir))
		return 1
	if not transcript.lstrip().startswith(("USE version", "Picked up")):
		print("USE did not start; see %s/transcript.txt" % workdir)
		return 2
	try:
		outs = answers(transcript, cmds)
	except ValueError as e:
		print("cannot read the transcript: %s (see %s/transcript.txt)" % (e, workdir))
		return 2
	failures = []
	for k, (i, s, want) in enumerate(cases):
		tag = "body g%d start %d" % (i, s)
		gcall, gq, wcall, wq = outs[1 + 4 * k:5 + 4 * k]
		if gcall or wcall:
			failures.append("error: %s a call printed %r" % (tag, gcall or wcall))
			continue
		got, twin = value_of(gq), value_of(wq)
		if got is None:
			failures.append("error: %s ?c.n printed %r" % (tag, gq))
			continue
		if got != want:
			failures.append("value: %s ends with n = %d, the interpreter says %d" % (tag, got, want))
		if twin != got:
			failures.append("twin: %s goto body ends with n = %d, while body with %r" % (tag, got, twin))
	if not keep:
		shutil.rmtree(workdir, ignore_errors=True)
	if failures:
		print("FAIL %d findings over %d cases (%.0fs)" % (len(failures), len(cases), seconds))
		for f in failures[:40]:
			print("  " + f[:300])
		if len(failures) > 40:
			print("  ... %d more" % (len(failures) - 40))
		return 1
	print("PASS %d cases (%d bodies of 2 and 3 labelled statements, start n in 0..%d; %d runaway cases left "
		"out) in one USE run of %d commands, %.0fs" % (len(cases), len(runnable), max(STARTS), runaway,
		len(cmds), seconds))
	return 0


def main():
	ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
	sub = ap.add_subparsers(dest="cmd", required=True)
	c = sub.add_parser("check")
	c.add_argument("--jar", default=DEFAULT_JAR)
	c.add_argument("--use-home", default=os.environ.get("USE_HOME"))
	c.add_argument("--keep", help="folder that keeps model.use, cmds.cmd and transcript.txt")
	a = ap.parse_args()
	if not a.use_home or not os.path.isfile(os.path.join(a.use_home, "etc", "use.properties")):
		print("set USE_HOME or pass --use-home: a USE 7.5.0 folder with etc/use.properties", file=sys.stderr)
		return 2
	if not os.path.isfile(a.jar):
		print("missing input: %s" % a.jar, file=sys.stderr)
		return 2
	return check(os.path.abspath(a.jar), os.path.abspath(a.use_home), a.keep and os.path.abspath(a.keep))


if __name__ == "__main__":
	sys.exit(main())
