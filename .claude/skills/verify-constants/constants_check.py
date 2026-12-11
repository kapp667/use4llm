"""Check model constants and `assume` in the real USE jar over a small, fully enumerated scope.

The model declares `constants N : Integer, K : Set(Integer)` and three assumptions that mix them:
    Lower  N > -2
    Bound  K->forAll(x | x <= N + 2)
    Size   K->size() <= N + 2
For every N in -3..4 and every subset K of {0,1,2,3} (128 cases), one run of the USE shell reads one
command file. Each case is `reset`, `constants N = n, K = Set{...}`, `?N`, `?K`. Python decides the verdict
from the assumptions in declaration order and the check judges the transcript against it:
    accept   the command prints nothing exactly when every assumption holds, and then ?N and ?K print
             the given values.
    refuse   otherwise it prints one error line that names the first false assumption, and then ?N prints
             the "no values" error, so nothing was kept.
    reset    every case starts with `reset` after the previous case, so a value kept across `reset`
             shows as a wrong ?N or as "already have values".

    python3 -I constants_check.py check [--jar J] [--use-home H] [--keep DIR]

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
N_RANGE = range(-3, 5)
UNIVERSE = range(4)
CMD_NAME = "cmds.cmd"

MODEL = """model ConstantsCheck

constants
  N : Integer
  K : Set(Integer)

assume Lower: N > -2
assume Bound: K->forAll(x | x <= N + 2)
assume Size: K->size() <= N + 2
"""

# Each assumption as a Python predicate, in declaration order.
ASSUMES = [
	("Lower", lambda n, k: n > -2),
	("Bound", lambda n, k: all(x <= n + 2 for x in k)),
	("Size", lambda n, k: len(k) <= n + 2),
]

NO_VALUES = "The model constants N, K have no values."


def lit(s):
	return "Set{" + ",".join(str(x) for x in sorted(s)) + "}"


def all_subsets(universe):
	for r in range(len(universe) + 1):
		for c in itertools.combinations(sorted(universe), r):
			yield frozenset(c)


def first_false(n, k):
	for name, pred in ASSUMES:
		if not pred(n, k):
			return name
	return None


def build_cases():
	return [(n, k) for n in N_RANGE for k in all_subsets(UNIVERSE)]


def build_commands(cases):
	cmds = []
	for n, k in cases:
		cmds += ["reset", "constants N = %d, K = %s" % (n, lit(k)), "?N", "?K"]
	cmds.append("exit")
	return cmds


def run_use(jar, home, workdir, cmds):
	with open(os.path.join(workdir, "model.use"), "w", newline="\n") as f:
		f.write(MODEL)
	with open(os.path.join(workdir, CMD_NAME), "w", newline="\n") as f:
		f.write("\n".join(cmds) + "\n")
	t0 = time.time()
	p = subprocess.run(["java", "-Djava.awt.headless=true", "-Djava.util.prefs.userRoot=" + workdir,
		"-Djava.io.tmpdir=" + workdir, "-jar", jar, "-H=" + home, "-nogui", "-nr",
		"model.use", CMD_NAME], cwd=workdir, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
		stderr=subprocess.STDOUT, text=True, timeout=600)
	with open(os.path.join(workdir, "transcript.txt"), "w", newline="\n") as f:
		f.write(p.stdout)
	return p.stdout, time.time() - t0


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


def parse_set(text):
	m = re.fullmatch(r"Set\{([-0-9,]*)\}", text)
	if not m:
		raise ValueError("not a set of integers: %r" % text)
	return frozenset(int(x) for x in m.group(1).split(",") if x)


def value_of(lines):
	if not lines or not lines[0].startswith("-> "):
		return None
	return lines[0][3:].rsplit(" : ", 1)[0]


def check(jar, home, keep):
	cases = build_cases()
	cmds = build_commands(cases)
	workdir = keep or tempfile.mkdtemp(prefix="verify-constants-")
	os.makedirs(workdir, exist_ok=True)
	transcript, seconds = run_use(jar, home, workdir, cmds)
	if not transcript.lstrip().startswith(("USE version", "Picked up")):
		print("USE did not start; see %s/transcript.txt" % workdir)
		return 2
	try:
		outs = answers(transcript, cmds)
	except ValueError as e:
		print("cannot read the transcript: %s (see %s/transcript.txt)" % (e, workdir))
		return 2
	failures = []
	accepted = refused = 0
	for i, (n, k) in enumerate(cases):
		tag = "N=%d K=%s" % (n, lit(k))
		reset, give, qn, qk = outs[4 * i:4 * i + 4]
		if reset:
			failures.append("reset: %s printed %r" % (tag, reset))
		want = first_false(n, k)
		if want is None:
			accepted += 1
			if give:
				failures.append("accept: %s refused with %r although every assume holds" % (tag, give))
				continue
			if value_of(qn) != str(n):
				failures.append("value: %s ?N printed %r, expected %d" % (tag, qn, n))
			v = value_of(qk)
			try:
				got = parse_set(v) if v is not None else None
			except ValueError:
				got = None
			if got != k:
				failures.append("value: %s ?K printed %r, expected %s" % (tag, qk, lit(k)))
		else:
			refused += 1
			if not give:
				failures.append("refuse: %s accepted although assume %s is false" % (tag, want))
			else:
				m = re.match(r"Error: Assumption `(\w+)' is false", give[0])
				if len(give) != 1 or not m:
					failures.append("refuse: %s printed %r, expected an error for assume %s" % (tag, give, want))
				elif m.group(1) != want:
					failures.append("name: %s named assume %s, the first false one is %s" % (tag, m.group(1), want))
			if not (qn and NO_VALUES in qn[0] and not value_of(qn)):
				failures.append("kept: %s ?N printed %r after a refused command" % (tag, qn))
	if not keep:
		shutil.rmtree(workdir, ignore_errors=True)
	if failures:
		print("FAIL %d findings over %d cases (%.0fs)" % (len(failures), len(cases), seconds))
		for f in failures[:40]:
			print("  " + f[:300])
		if len(failures) > 40:
			print("  ... %d more" % (len(failures) - 40))
		return 1
	print("PASS %d cases (N in %d..%d, K every subset of 0..%d; %d accepted, %d refused) in one USE run "
		"of %d commands, %.0fs" % (len(cases), min(N_RANGE), max(N_RANGE), max(UNIVERSE), accepted, refused,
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
