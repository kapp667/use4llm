"""Check `Set(T)->powerset()` in the real USE jar over every subset of a small universe.

For every subset S of {0,...,6} (128 sets, 2187 subsets in all), one batch run of the USE shell evaluates
    ?Set{S}->powerset()
    ?Set{S}->powerset()->size()
    ?Set{S}->powerset()->forAll(t | Set{S}->includesAll(t))
and the check judges the answers against a model computed in Python.

For each S the printed result must satisfy four conditions.
    count      it has 2^|S| elements, and `->size()` says 2^|S|.
    subset     every element is a subset of S, and the OCL `forAll ... includesAll` says true.
    distinct   no two printed elements are equal.
    complete   every subset of S is in it, so the printed family equals the one Python builds.
Two boundary queries follow: a 16-element set must have 65536 subsets, and a 17-element set must give
the explicit "Could not evaluate" error, not a number.

    python3 -I powerset_check.py check [--jar J] [--use-home H] [--keep DIR]

Exit 0 and a PASS line when every condition holds; exit 1 and a FAIL list otherwise; exit 2 when USE
could not be run or its transcript could not be read.
"""

import argparse
import itertools
import os
import shutil
import subprocess
import sys
import tempfile
import time

sys.dont_write_bytecode = True

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
DEFAULT_JAR = os.path.join(REPO, "use-gui", "target", "use-gui.jar")
UNIVERSE = range(7)
CMD_NAME = "cmds.cmd"


def lit(s):
	return "Set{" + ",".join(str(x) for x in sorted(s)) + "}"


def all_subsets(universe):
	for r in range(len(universe) + 1):
		for c in itertools.combinations(sorted(universe), r):
			yield frozenset(c)


def parse_value(text):
	"""Parse USE's printed `Set{...}` of integers or of sets into frozensets. Returns (list, rest)."""
	def parse(i):
		if text.startswith("Set{", i):
			i += 4
			items = []
			if text[i] == "}":
				return items, i + 1
			while True:
				item, i = parse(i)
				items.append(item)
				if text[i] == ",":
					i += 1
				elif text[i] == "}":
					return items, i + 1
				else:
					raise ValueError("bad character at %d in %r" % (i, text))
		j = i
		while j < len(text) and text[j] in "-0123456789":
			j += 1
		if j == i:
			raise ValueError("bad value at %d in %r" % (i, text))
		return int(text[i:j]), j
	value, end = parse(0)
	if end != len(text):
		raise ValueError("trailing text in %r" % text)
	return value


def build_commands():
	queries = []
	for s in all_subsets(UNIVERSE):
		lt = lit(s)
		queries.append(("value", s, "?%s->powerset()" % lt))
		queries.append(("size", s, "?%s->powerset()->size()" % lt))
		queries.append(("forall", s, "?%s->powerset()->forAll(t | %s->includesAll(t))" % (lt, lt)))
	queries.append(("big16", None, "?Set{1..16}->powerset()->size()"))
	queries.append(("big17", None, "?Set{1..17}->powerset()->size()"))
	return queries


def run_use(jar, home, workdir, queries):
	with open(os.path.join(workdir, "model.use"), "w", newline="\n") as f:
		f.write("model PowerSetCheck\n")
	with open(os.path.join(workdir, CMD_NAME), "w", newline="\n") as f:
		for _, _, q in queries:
			f.write(q + "\n")
		f.write("exit\n")
	t0 = time.time()
	p = subprocess.run(["java", "-Djava.awt.headless=true", "-Djava.util.prefs.userRoot=" + workdir,
		"-Djava.io.tmpdir=" + workdir, "-jar", jar, "-H=" + home, "-nogui", "-nr",
		"model.use", CMD_NAME], cwd=workdir, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
		stderr=subprocess.STDOUT, text=True, timeout=600)
	with open(os.path.join(workdir, "transcript.txt"), "w", newline="\n") as f:
		f.write(p.stdout)
	return p.stdout, time.time() - t0


def answers(transcript, queries):
	"""Answer line of each query, from the transcript. Raises ValueError when a query got no answer."""
	prefix = CMD_NAME + "> "
	got = {}
	cur = None
	for line in transcript.splitlines():
		if line.startswith(prefix):
			cur = line[len(prefix):]
			got[cur] = []
		elif cur is not None:
			got[cur].append(line)
	out = []
	for _, _, q in queries:
		if q not in got or not got[q]:
			raise ValueError("no answer printed for " + q)
		out.append(got[q][0])
	return out


def value_of(line):
	if not line.startswith("-> "):
		return None
	return line[3:].rsplit(" : ", 1)[0]


def check(jar, home, keep):
	queries = build_commands()
	workdir = keep or tempfile.mkdtemp(prefix="verify-powerset-")
	os.makedirs(workdir, exist_ok=True)
	transcript, seconds = run_use(jar, home, workdir, queries)
	if not transcript.lstrip().startswith(("USE version", "Picked up")):
		print("USE did not start; see %s/transcript.txt" % workdir)
		return 2
	try:
		lines = answers(transcript, queries)
	except ValueError as e:
		print("cannot read the transcript: %s (see %s/transcript.txt)" % (e, workdir))
		return 2
	failures = []
	counts = {"sets": 0, "subsets": 0, "queries": len(queries)}
	for (kind, s, q), line in zip(queries, lines):
		val = value_of(line)
		if kind == "value":
			counts["sets"] += 1
			n = len(s)
			if val is None:
				failures.append("%s: no value, got %r" % (q, line))
				continue
			try:
				family = parse_value(val)
			except ValueError as e:
				failures.append("%s: unreadable value (%s)" % (q, e))
				continue
			counts["subsets"] += len(family)
			elems = [frozenset(x) for x in family]
			if len(family) != 2 ** n:
				failures.append("count: %s has %d elements, expected %d" % (q, len(family), 2 ** n))
			bad = [sorted(e) for e in elems if not e <= s]
			if bad:
				failures.append("subset: %s has non-subsets %s" % (q, bad))
			if len(set(elems)) != len(elems):
				failures.append("distinct: %s repeats an element" % q)
			missing = [sorted(e) for e in all_subsets(s) if e not in set(elems)]
			if missing:
				failures.append("complete: %s lacks %s" % (q, missing))
		elif kind == "size":
			if val != str(2 ** len(s)):
				failures.append("size: %s printed %r, expected %d" % (q, line, 2 ** len(s)))
		elif kind == "forall":
			if val != "true":
				failures.append("forall: %s printed %r, expected true" % (q, line))
		elif kind == "big16":
			if val != "65536":
				failures.append("limit: %s printed %r, expected 65536" % (q, line))
		elif kind == "big17":
			if not line.startswith("-> Could not evaluate.") or "limit is 16" not in line:
				failures.append("limit: %s printed %r, expected the 16-element limit error" % (q, line))
	if not keep:
		shutil.rmtree(workdir, ignore_errors=True)
	if failures:
		print("FAIL %d findings over %d sets (%.0fs)" % (len(failures), counts["sets"], seconds))
		for f in failures[:40]:
			print("  " + f[:300])
		if len(failures) > 40:
			print("  ... %d more" % (len(failures) - 40))
		return 1
	print("PASS %d sets over 0..%d, %d subsets checked (count, subset, distinct, complete), "
		"%d queries in one USE run, limit 16 ok and 17 refused, %.0fs"
		% (counts["sets"], max(UNIVERSE), counts["subsets"], counts["queries"], seconds))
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
