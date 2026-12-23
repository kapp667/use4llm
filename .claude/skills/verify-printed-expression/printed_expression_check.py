"""Check that USE prints, re-reads and evaluates `@pre` as written, over a small grammar of postconditions.

A path starts at `self` or at a collection that holds it, and has one or more steps that can each be marked `@pre`: an
attribute, a tuple part, a query operation, a navigation (also from a link object, with a qualifier value or with a
source role) and a call over a collection. Each path gives two postconditions of one operation, `path = v` and
`path <> v`, where `v` is the value that a Python model computes from the state before and the state after the call.
So the first is true and the second is false, and the failure message of the second shows the path. For 4 changes of
the state the check runs the real USE shell, prints the model with `-cp`, prints that print again and runs the
script on the printed model.

    python3 -I printed_expression_check.py check [--jar J] [--use-home H] [--keep DIR] [--jobs N]

Exit 0 and a PASS line when every path agrees; exit 1 and a FAIL list otherwise; exit 2 when USE could not be run.
"""

import argparse
import concurrent.futures
import copy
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
DEFAULT_JAR = os.path.join(REPO, "bazel-bin", "use-assembly", "use_home", "lib", "use-gui.jar")

MODEL = """model PrintedExpressionCheck

class A
attributes
  x : Integer
  key : String
  t : Tuple(n:Integer)
operations
  twice() : Integer = self.x * 2
  total() : Integer = self.b.x->sum()
  run()
%s
end

class B
attributes
  x : Integer
operations
  dbl() : Integer = self.x * 2
end

association P between
  A[*] role pa
  B[*] role b
end

associationclass L between
  A[*] role la
  B[*] role lb
end

association Q between
  A[*] role qa qualifier (s : String)
  B[*] role q
end

association R between
  A[*] role a1
  A[*] role a2
  B[*] role r
end
"""

# The state before the call, as changes of the empty state.
BEFORE = [("new", "A", "a1"), ("new", "A", "a2"), ("new", "B", "b1"), ("new", "B", "b2"),
	("set", "a1", "x", 10), ("set", "a1", "key", "k"), ("set", "a1", "t", 3), ("set", "b1", "x", 1), ("set", "b2", "x", 2),
	("insert", "P", "a1", "b1"), ("link", "l1", "a1", "b1"), ("insert", "Q", "a1", "k", "b1"),
	("insert", "Q", "a1", "m", "b2"), ("insert", "R", "a1", "a2", "b1"), ("insert", "R", "a2", "a1", "b2")]
# What the call changes. Only `objects` creates objects, and only `destroyed` destroys one, the link object `l1`.
CHANGES = {
	"values": [("set", "a1", "x", 20), ("set", "a1", "key", "m"), ("set", "a1", "t", 4), ("set", "b1", "x", 5),
		("set", "b2", "x", 7)],
	"links": [("delete", "P", "a1", "b1"), ("insert", "P", "a1", "b2"), ("delete", "Q", "a1", "k", "b1"),
		("insert", "Q", "a1", "k", "b2"), ("delete", "R", "a1", "a2", "b1"), ("insert", "R", "a1", "a2", "b2"),
		("delete", "R", "a2", "a1", "b2"), ("insert", "R", "a2", "a1", "b1"), ("link", "l2", "a1", "b2")],
	"objects": [("new", "B", "b3"), ("set", "b3", "x", 30), ("set", "b1", "x", 6), ("insert", "P", "a1", "b3"),
		("insert", "Q", "a1", "k", "b3"), ("insert", "R", "a1", "a2", "b3"), ("insert", "R", "a2", "a1", "b3"),
		("link", "l3", "a1", "b3")],
	"destroyed": [("destroy", "l1")],
}


def apply(state, change):
	kind = change[0]
	if kind == "new":
		state["objects"].add(change[2])
	elif kind == "set":
		state["attributes"][change[1], change[2]] = change[3]
	elif kind == "link":
		state["objects"].add(change[1])
		state["links"][change[1]] = change[3]
	elif kind == "destroy":
		state["objects"].remove(change[1])
		del state["links"][change[1]]
	elif kind == "insert":
		state[change[1]].add(change[2:])
	else:
		state[change[1]].remove(change[2:])


def command(change):
	kind = change[0]
	if kind == "new":
		return "!new %s('%s')" % (change[1], change[2])
	if kind == "set":
		value = {"key": "'%s'", "t": "Tuple{n=%d}"}.get(change[2], "%d") % change[3]
		return "!set %s.%s := %s" % (change[1], change[2], value)
	if kind == "destroy":
		return "!destroy " + change[1]
	if kind == "link":
		return "!new L('%s') between (%s,%s)" % change[1:]
	if change[1] == "Q":
		ends = "(%s{'%s'},%s)" % change[2:]
	else:
		ends = "(%s)" % ",".join(change[2:])
	return "!%s %s %s %s" % (kind, ends, "into" if kind == "insert" else "from", change[1])


def states(name):
	before = {"objects": set(), "attributes": {}, "links": {}, "P": set(), "Q": set(), "R": set()}
	for change in BEFORE:
		apply(before, change)
	after = copy.deepcopy(before)
	for change in CHANGES[name]:
		apply(after, change)
	return before, after


# The values that a step reads in one state. A property of an object that the state lacks is undefined (None).

def attribute(state, o, name):
	return state["attributes"][o, name] if o in state["objects"] else None


def double(state, o):
	return 2 * attribute(state, o, "x") if o in state["objects"] else None


def total(state):
	return sum(attribute(state, b, "x") for _, b in state["P"])


def targets(state, nav, key):
	if nav == "b":
		return sorted(b for _, b in state["P"])
	if nav == "q":
		return sorted(b for _, k, b in state["Q"] if k == key)
	if nav == "l":
		return sorted(state["links"])
	source = 0 if nav == "r[a1]" else 1
	return sorted(end[2] for end in state["R"] if end[source] == "a1")


def lit(value, spaced):
	"""A value as a literal, printed as `-cp` does (spaced) or as a failure message does."""
	if isinstance(value, list):
		kind, items = ("Bag", value[1:]) if value[:1] == ["Bag"] else ("Set", value)
		shown = [lit(v, spaced) for v in items]
		return kind + ("{%s}" % ", ".join(shown) if spaced else " {%s}" % ",".join(shown))
	if value is None:
		return "null"
	if value == DESTROYED:
		return "L.allInstances@pre()" if spaced else "L.allInstances@pre"
	if isinstance(value, str):
		return "%s.byUseId('%s')" % ("L" if value.startswith("l") else "B", value)
	return str(value)


# `byUseId` finds no destroyed object, so the set of the one link object of the state before is written this way.
DESTROYED = "destroyed"


def at(mark):
	return "@pre" if mark else ""


class Path:
	"""One path: its source text, the two printed forms, its value and why its value is not judged, if so."""

	def __init__(self, name, marks, source, message=None, printed=None, value=None, skipped=None):
		self.name, self.marks, self.source, self.value, self.skipped = name, marks, source, value, skipped
		self.message = message or source
		self.printed = printed or self.message


def collected(name, marks, source, over, variable, type_name, body, value, skipped=None):
	"""A path that USE turns into `over->collect(variable | body)`."""
	return Path(name, marks, source,
		"%s->collect(%s : %s | %s)" % (over.replace("Set{", "Set {").replace("Bag{", "Bag {"), variable, type_name, body),
		"%s->collect( %s:%s | %s )" % (over, variable, type_name, body), value, skipped)


def paths(before, after):
	"""Every path of the grammar with every choice of marks, valued on the states before and after the call."""
	st = lambda mark: before if mark else after
	for f in (False, True):
		yield Path("x", (f,), "self.x" + at(f), value=attribute(st(f), "a1", "x"))
		yield Path("twice", (f,), "self.twice%s()" % at(f), value=double(st(f), "a1"))
		yield Path("total", (f,), "self.total%s()" % at(f), value=total(st(f)))
		for name, read in (("x", lambda s: attribute(s, "a1", "x")), ("twice", lambda s: double(s, "a1")),
				("total", total)):
			call = "" if name == "x" else "()"
			yield collected("Set{self}." + name, (f,), "Set{self}.%s%s%s" % (name, at(f), call), "Set{self}", "$e", "A",
				"$e.%s%s%s" % (name, at(f), call), ["Bag", read(st(f))])
	for f, g in itertools.product((False, True), repeat=2):
		# A tuple has no state of its own: a mark on the part alone does not reach the attribute that holds the tuple.
		skipped = "a mark on a tuple part whose tuple has none" if g and not f else None
		value = attribute(st(f), "a1", "t")
		source = "self.t%s.n%s" % (at(f), at(g))
		yield Path("t.n", (f, g), source, value=value, skipped=skipped)
		yield collected("Bag{self.t}.n", (f, g), "Bag{self.t%s}.n%s" % (at(f), at(g)), "Bag{self.t%s}" % at(f), "$e",
			"Tuple(n:Integer)", "$e.n" + at(g), ["Bag", value], skipped)

	navigations = [("b", "b", (), lambda s, k: targets(s, "b", None)),
		("q['k']", "q['k']", (), lambda s, k: targets(s, "q", "k")),
		("q[self.key]", "q[self.key%s]", (False, True), lambda s, k: targets(s, "q", attribute(st(k), "a1", "key"))),
		("r[a1]", "r[a1]", (), lambda s, k: targets(s, "r[a1]", None)),
		("r[a2]", "r[a2]", (), lambda s, k: targets(s, "r[a2]", None))]
	for name, text, keys, read in navigations:
		for f, key in itertools.product((False, True), keys or (False,)):
			nav = "self.%s%s" % (text % at(key) if keys else text, at(f))
			found = read(st(f), key)
			marks = (f, key) if keys else (f,)
			yield Path(name, marks, nav, value=found)
			step = "%s%s" % (text % at(key) if keys else text, at(f))
			yield collected("Set{self}." + name, marks, "Set{self}." + step, "Set{self}", "$e", "A", "$e." + step,
				["Bag"] + found)
			for g in (False, True):
				yield collected(name + ".x", marks + (g,), "%s.x%s" % (nav, at(g)), nav, "$e", "B", "$e.x" + at(g),
					["Bag"] + [attribute(st(g), b, "x") for b in found])
				yield collected(name + ".dbl", marks + (g,), "%s.dbl%s()" % (nav, at(g)), nav, "$e", "B",
					"$e.dbl%s()" % at(g), ["Bag"] + [double(st(g), b) for b in found])

	for f in (False, True):
		links = targets(st(f), "l", None)
		nav = "self.l" + at(f)
		gone = any(k not in after["objects"] for k in links)
		yield Path("l", (f,), nav, value=DESTROYED if gone else links)
		for g in (False, True):
			# The end of a link object that the state read lacks is undefined.
			ends = [st(g)["links"].get(k) for k in links]
			over = "%s->collect($e : L | $e.lb%s)" % (nav, at(g))
			printed_over = "%s->collect( $e:L | $e.lb%s )" % (nav, at(g))
			yield collected("l.lb", (f, g), "%s.lb%s" % (nav, at(g)), nav, "$e", "L", "$e.lb" + at(g), ["Bag"] + ends)
			yield Path("k.lb", (f, g), "%s->collect(k | k.lb%s)" % (nav, at(g)),
				"%s->collect(k : L | k.lb%s)" % (nav, at(g)), "%s->collect( k:L | k.lb%s )" % (nav, at(g)),
				["Bag"] + ends)
			for h in (False, True):
				values = ["Bag"] + [attribute(st(h), b, "x") for b in ends]
				yield Path("l.lb.x", (f, g, h), "%s.lb%s.x%s" % (nav, at(g), at(h)),
					"%s->collect($e : B | $e.x%s)" % (over, at(h)), "%s->collect( $e:B | $e.x%s )" % (printed_over, at(h)),
					values)
				yield Path("k.lb.x", (f, g, h), "%s->collect(k | k.lb%s.x%s)" % (nav, at(g), at(h)),
					"%s->collect(k : L | k.lb%s.x%s)" % (nav, at(g), at(h)),
					"%s->collect( k:L | k.lb%s.x%s )" % (nav, at(g), at(h)), values)


def same(a, b):
	"""Equality of two values as OCL has it: the order of a set or a bag does not count."""
	if isinstance(a, list):
		return sorted(map(str, a)) == sorted(map(str, b))
	return a == b


def blind_marks():
	"""The marks that no judged case tells from their absence: a gap of the grammar or of the four changes."""
	seen, told = set(), set()
	for change in CHANGES:
		values = {(p.name, p.marks): p for p in paths(*states(change))}
		for (name, marks), path in values.items():
			for i, mark in enumerate(marks):
				seen.add((name, i))
				other = values[name, marks[:i] + (not mark,) + marks[i + 1:]]
				if not path.skipped and not other.skipped and not same(path.value, other.value):
					told.add((name, i))
	return seen - told


# A mark on a tuple part cannot change a value.
INERT = {("t.n", 1), ("Bag{self.t}.n", 1)}


def use(jar, use_home, folder, *args):
	p = subprocess.run(["java", "-Djava.awt.headless=true", "-Djava.util.prefs.userRoot=" + folder,
		"-Djava.io.tmpdir=" + folder, "-jar", jar, "-H=" + use_home, "-nogui", "-nr", *args],
		cwd=folder, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
		timeout=300, check=False)
	return "\n".join(line for line in p.stdout.splitlines() if not line.startswith("Picked up ")) + "\n"


def write(folder, name, text):
	with open(os.path.join(folder, name), "w", newline="\n") as f:
		f.write(text)


def verdicts(transcript):
	"""Each postcondition of the run: true, or the last line of its evaluation when it is false."""
	found, name = {}, None
	for line in transcript.splitlines():
		header = re.fullmatch(r"postcondition `(\w+)' is (true|false)", line)
		if header:
			name = header[1]
			found[name] = True if header[2] == "true" else ""
		elif name and line.startswith("  ") and found[name] is not True:
			found[name] = line.strip()
		else:
			name = None
	return found


def run_change(jar, use_home, workdir, change):
	"""The findings for one change of the state, and the numbers of postconditions judged and printed."""
	folder = os.path.join(workdir, change)
	os.makedirs(folder)
	cases = list(paths(*states(change)))
	posts, expected_prints, expected = [], [], {}
	for i, path in enumerate(cases):
		for prefix, op, holds in (("E", "=", True), ("U", "<>", False)):
			name = "%s%d" % (prefix, i)
			posts.append("    post %s: %s %s %s" % (name, path.source, op, lit(path.value, True)))
			expected_prints.append("post %s: (%s %s %s)" % (name, path.printed, op, lit(path.value, True)))
			expected[name] = (path, holds, "(%s %s %s) : Boolean = false" % (path.message, op, lit(path.value, False)))
	write(folder, "model.use", MODEL % "\n".join(posts))
	write(folder, "cmds.cmd", "\n".join([command(c) for c in BEFORE] + ["!openter a1 run()"]
		+ [command(c) for c in CHANGES[change]] + ["!opexit", "exit"]) + "\n")
	run = use(jar, use_home, folder, "model.use", "cmds.cmd")
	printed = use(jar, use_home, folder, "-cp", "model.use")
	write(folder, "transcript.txt", run)
	write(folder, "printed.use", printed)
	got = verdicts(run)
	if not got:
		return None, run
	findings = []
	judged = 0
	for name, (path, holds, last) in expected.items():
		actual = got.get(name)
		if not path.skipped:
			judged += 1
			if (actual is True) != holds:
				findings.append("verdict: %s: %s `%s' is %s, the model says %s"
					% (change, name, path.source, "true" if actual is True else "false", "true" if holds else "false"))
				continue
		if isinstance(actual, str) and actual != last:
			findings.append("message: %s: %s `%s' shows %r, expected %r" % (change, name, path.source, actual, last))
	shown = [line.strip() for line in printed.splitlines() if line.lstrip().startswith("post ")]
	if len(shown) != len(expected_prints):
		findings.append("print: %s: -cp shows %d postconditions of %d" % (change, len(shown), len(expected_prints)))
	findings += ["print: %s: -cp shows %r, expected %r" % (change, a, b) for a, b in zip(shown, expected_prints) if a != b]
	again = use(jar, use_home, folder, "-cp", "printed.use")
	write(folder, "printed-again.use", again)
	if again != printed:
		findings.append("print: %s: the printed model does not print the same text again, see printed-again.use" % change)
	rerun = use(jar, use_home, folder, "printed.use", "cmds.cmd")
	write(folder, "rerun.txt", rerun)
	if rerun != run:
		findings.append("print: %s: the printed model does not give the same transcript, see rerun.txt" % change)
	return findings, (judged, len(expected))


def check(jar, use_home, keep, jobs):
	blind = blind_marks() - INERT
	if blind:
		print("no change tells these marks from their absence, so the check is too weak: %s" % sorted(blind))
		return 2
	workdir = keep or tempfile.mkdtemp(prefix="verify-printed-expression-")
	t0 = time.time()
	with concurrent.futures.ThreadPoolExecutor(jobs) as pool:
		results = list(pool.map(lambda change: run_change(jar, use_home, workdir, change), CHANGES))
	seconds = time.time() - t0
	broken = [detail for findings, detail in results if findings is None]
	if broken:
		print("USE did not run the script:\n%s" % broken[0][:2000])
		return 2
	failures = [f for findings, _ in results for f in findings]
	judged = sum(numbers[0] for _, numbers in results)
	printed = sum(numbers[1] for _, numbers in results)
	if not keep:
		shutil.rmtree(workdir, ignore_errors=True)
	if failures:
		print("FAIL %d findings over %d postconditions (%.0fs)" % (len(failures), printed, seconds))
		for f in failures[:20]:
			print("  " + f[:300])
		if len(failures) > 20:
			print("  ... %d more" % (len(failures) - 20))
		return 1
	print("PASS %d postconditions printed, %d verdicts judged (%d paths with every choice of @pre, over %d changes"
		" of the state) in %.0fs" % (printed, judged, len(list(paths(*states("values")))), len(CHANGES), seconds))
	return 0


def main():
	ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
	sub = ap.add_subparsers(dest="cmd", required=True)
	c = sub.add_parser("check")
	c.add_argument("--jar", default=DEFAULT_JAR)
	c.add_argument("--use-home", default=os.environ.get("USE_HOME"))
	c.add_argument("--keep", help="folder that keeps one folder per change, with the models and transcripts")
	c.add_argument("--jobs", type=int, default=min(3, os.cpu_count() or 1))
	a = ap.parse_args()
	if not a.use_home or not os.path.isfile(os.path.join(a.use_home, "etc", "use.properties")):
		print("set USE_HOME or pass --use-home: a USE 7.5.0 folder with etc/use.properties", file=sys.stderr)
		return 2
	if not os.path.isfile(a.jar):
		print("missing input: %s" % a.jar, file=sys.stderr)
		return 2
	return check(os.path.abspath(a.jar), os.path.abspath(a.use_home), a.keep and os.path.abspath(a.keep), a.jobs)


if __name__ == "__main__":
	sys.exit(main())
