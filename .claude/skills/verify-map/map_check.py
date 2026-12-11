"""Check `Map(K, V)` in the real USE jar over every map of a small scope.

The scope is every map from a non-empty subset of the keys {0,1,2,3} to the values {'a','b'}: 80 maps.
One batch run of the USE shell evaluates, for each map m written as a literal M,
    ?M                         literal   the printed text, keys in sorted order, typed Map(Integer, String)
    ?Mrev                      order     the same pairs written in reverse order print the same text
    ?Mdup                      dup       M with its first key repeated at the end: the last value wins
    ?M = Mrev                  equal     true
    ?M->keys()                 keys      the key set
    ?M->get(k)       k in 0..4 get       the value, or `null : OclVoid` for a key not in m
    ?M->put(k, v)    k in 0..4, v in a,b   put       the printed map (k :> v) @@ m
    ?M->put(k, v) = M                     putequal  true exactly when Python's dicts are equal
and the check compares every answer with a Python dict.
It also evaluates, for every subset S of the keys {0,1,2} and every subset T of the values {'a','b','c'},
empty sets included (64 pairs),
    ?S->functions(T)           functions  every total map from S to T, in USE's order, as Python enumerates them
    ?S->functions(T)->size()   fsize      |T|^|S|

    python3 -I map_check.py check [--jar J] [--use-home H] [--keep DIR]

Exit 0 and a PASS line when every answer matches; exit 1 and a FAIL list otherwise; exit 2 when USE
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
KEYS = range(4)
PROBE_KEYS = range(5)  # key 4 is never in a map
VALUES = ("a", "b")
CMD_NAME = "cmds.cmd"
TYPE = "Map(Integer, String)"
FKEYS = range(3)  # the functions scope
FVALUES = ("a", "b", "c")


def all_maps():
	for r in range(1, len(KEYS) + 1):
		for dom in itertools.combinations(KEYS, r):
			for vals in itertools.product(VALUES, repeat=r):
				yield dict(zip(dom, vals))


def lit(pairs):
	return "Map{" + ", ".join("%d |-> '%s'" % kv for kv in pairs) + "}"


def printed(m):
	"""The text USE must print for map m: keys in sorted order."""
	return lit(sorted(m.items()))


def subsets(xs):
	for r in range(len(xs) + 1):
		yield from itertools.combinations(xs, r)


def set_lit(xs, fmt, empty):
	"""A Set literal of xs; the empty set is written `empty`, a typed set minus its element."""
	return "Set{" + ", ".join(fmt % x for x in xs) + "}" if xs else empty


def functions_queries():
	"""s->functions(t): every total map from s to t. Within one result every map has the key set s, so
	MapValue.compareTo orders them by their values in key order, which is the order of the tuples below.
	An empty result prints the type Set(OclVoid), as spec claim 9 measured."""
	queries = []
	for s in subsets(FKEYS):
		for t in subsets(FVALUES):
			maps = [dict(zip(s, vals)) for vals in sorted(itertools.product(t, repeat=len(s)))]
			want = ("-> Set{%s} : Set(%s)" % (",".join(printed(m) for m in maps), TYPE) if maps
				else "-> Set{} : Set(OclVoid)")
			q = "?%s->functions(%s)" % (set_lit(s, "%d", "Set{0}->excluding(0)"),
				set_lit(t, "'%s'", "Set{'a'}->excluding('a')"))
			queries.append(("functions", want, q))
			queries.append(("fsize", "-> %d : Integer" % len(t) ** len(s), q + "->size()"))
	return queries


def build_commands():
	queries = functions_queries()  # (kind, expected answer line, query)
	for m in all_maps():
		ms = printed(m)
		rev = lit(sorted(m.items(), reverse=True))
		k0 = min(m)
		other = "b" if m[k0] == "a" else "a"
		dup = dict(m)
		dup[k0] = other
		queries.append(("literal", "-> %s : %s" % (ms, TYPE), "?" + ms))
		queries.append(("order", "-> %s : %s" % (ms, TYPE), "?" + rev))
		queries.append(("dup", "-> %s : %s" % (printed(dup), TYPE),
			"?" + lit(sorted(m.items()) + [(k0, other)])))
		queries.append(("equal", "-> true : Boolean", "?%s = %s" % (ms, rev)))
		queries.append(("keys", "-> Set{%s} : Set(Integer)" % ",".join(str(k) for k in sorted(m)),
			"?%s->keys()" % ms))
		for k in PROBE_KEYS:
			want = "-> '%s' : String" % m[k] if k in m else "-> null : OclVoid"
			queries.append(("get", want, "?%s->get(%d)" % (ms, k)))
			for v in VALUES:
				put = dict(m)
				put[k] = v
				queries.append(("put", "-> %s : %s" % (printed(put), TYPE), "?%s->put(%d, '%s')" % (ms, k, v)))
				queries.append(("putequal", "-> %s : Boolean" % str(put == m).lower(),
					"?%s->put(%d, '%s') = %s" % (ms, k, v, ms)))
	return queries


def run_use(jar, home, workdir, queries):
	with open(os.path.join(workdir, "model.use"), "w", newline="\n") as f:
		f.write("model MapCheck\n")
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
	"""First line printed after each query, in order. Raises ValueError when a query got no answer."""
	prefix = CMD_NAME + "> "
	got = []
	for line in transcript.splitlines():
		if line.startswith(prefix):
			got.append([line[len(prefix):]])
		elif got:
			got[-1].append(line)
	got = [g for g in got if g[0] != "exit"]
	if len(got) != len(queries):
		raise ValueError("%d queries echoed, %d sent" % (len(got), len(queries)))
	out = []
	for (_, _, q), g in zip(queries, got):
		if g[0] != q or len(g) < 2:
			raise ValueError("no answer printed for " + q)
		out.append(g[1])
	return out


def check(jar, home, keep):
	queries = build_commands()
	workdir = keep or tempfile.mkdtemp(prefix="verify-map-")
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
	failures = ["%s: %s printed %r, expected %r" % (kind, q, line, want)
		for (kind, want, q), line in zip(queries, lines) if line != want]
	if not keep:
		shutil.rmtree(workdir, ignore_errors=True)
	nmaps = sum(1 for _ in all_maps())
	npairs = sum(1 for kind, _, _ in queries if kind == "functions")
	if failures:
		print("FAIL %d findings over %d maps (%.0fs)" % (len(failures), nmaps, seconds))
		for f in failures[:40]:
			print("  " + f[:300])
		if len(failures) > 40:
			print("  ... %d more" % (len(failures) - 40))
		return 1
	print("PASS %d maps from keys 0..%d to %s, keys probed 0..%d, and functions(t) for %d pairs of subsets "
		"of keys 0..%d and of %s, %d queries in one USE run "
		"(literal, order, dup, equal, keys, get, put, putequal, functions, fsize), %.0fs"
		% (nmaps, max(KEYS), "{" + ",".join(VALUES) + "}", max(PROBE_KEYS), npairs, max(FKEYS),
			"{" + ",".join(FVALUES) + "}", len(queries), seconds))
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
