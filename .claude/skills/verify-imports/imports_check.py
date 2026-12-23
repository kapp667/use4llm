"""Check which import graphs USE loads, and what the elements of an import do, over every case of six scopes in the real USE jar.

The first three scopes open import graphs. File `fI.use` holds `model MI` and `class CI`. An edge I -> J is the line
`import CJ from "fJ.use"` in `fI.use`. A broken file declares an attribute of the unknown type `MissingI`. The main model
is `f0.use`.
    any3     every graph of 1 to 3 files, each file valid or broken, with every set of edges, self-imports included
    dag5     every graph of 5 files whose edges go from a lower to a higher number, with at most one broken file
    names5   every such graph of 5 valid files in which `f3.use` and `f4.use` both hold `model M3`
One USE shell for each scope runs `open` on every graph. Python searches the graph and decides the answer:
    loads    exactly when no file reached from f0 is broken or imports two models of one name, and no import path from f0
             returns to a file already on that path
    error    the error of a broken file is printed once when f0 reaches the file, else never
    cycle    `Cycle detected` is printed exactly when such a returning path exists
    name     `Model already contains an imported model names` is printed exactly when a reached file imports two models
             of one name

The last three scopes give one script to a model that imports and to a model that declares the same elements itself, and
compare the answers. `elements.py` describes them.
    elements   a library of two classes, every combination of six relations, each form of import
    twice      two imports reach that library
    names      two files declare an element of one name

    python3 -I imports_check.py check [--jar J] [--use-home H] [--keep DIR] [--jobs N]

Exit 0 and a PASS line when every graph agrees; exit 1 and a FAIL list otherwise; exit 2 when USE could not be run.
"""

import argparse
import concurrent.futures
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time

sys.dont_write_bytecode = True

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)  # python3 -I leaves the folder of the script out

import elements  # noqa: E402

REPO = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
DEFAULT_JAR = os.path.join(REPO, "bazel-bin", "use-assembly", "use_home", "lib", "use-gui.jar")
RUN_TIMEOUT = 600
SHOWN = 5


def edge_sets(pairs):
	for mask in range(1 << len(pairs)):
		yield [p for k, p in enumerate(pairs) if mask >> k & 1]


def any3():
	for n in (1, 2, 3):
		for edges in edge_sets([(i, j) for i in range(n) for j in range(n)]):
			for mask in range(1 << n):
				yield list(range(n)), edges, {i for i in range(n) if mask >> i & 1}


def dag5():
	for edges in edge_sets([(i, j) for i in range(5) for j in range(i + 1, 5)]):
		for broken in (set(), {0}, {1}, {2}, {3}, {4}):
			yield list(range(5)), edges, broken


def names5():
	for edges in edge_sets([(i, j) for i in range(5) for j in range(i + 1, 5)]):
		yield [0, 1, 2, 3, 3], edges, set()


# A graph is (the model number of each file, the edges, the broken files).
GRAPHS = {"any3": any3, "dag5": dag5, "names5": names5}
SCOPES = {**GRAPHS, **elements.SCOPES}


def describe(graph):
	names, edges, broken = graph
	text = "%d files, imports %s" % (len(names), ", ".join("f%d->f%d" % e for e in edges) or "none")
	return text + ", broken %s" % (", ".join("f%d" % i for i in sorted(broken)) or "none")


def write_graph(folder, graph):
	names, edges, broken = graph
	os.makedirs(folder)
	for i, name in enumerate(names):
		lines = ['import C%d from "f%d.use"' % (j, j) for a, j in edges if a == i]
		lines += ["model M%d" % name, "class C%d" % i]
		if i in broken:
			lines += ["attributes", "  x : Missing%d" % i]
		with open(os.path.join(folder, "f%d.use" % i), "w", newline="\n") as f:
			f.write("\n".join(lines + ["end", ""]))


def expected(graph):
	"""The answer to one graph: does it load, does an import path return to itself, does a file import one name twice."""
	names, edges, broken = graph
	imports = {i: [j for a, j in edges if a == i] for i in range(len(names))}
	reached = set()
	todo = [0]
	while todo:
		i = todo.pop()
		if i not in reached:
			reached.add(i)
			todo += imports[i]

	def returns(i, path):
		return i in path or any(returns(j, path | {i}) for j in imports[i])

	cycle = returns(0, frozenset())
	clash = any(len({names[j] for j in imports[i]}) < len(imports[i]) for i in reached)
	return not cycle and not clash and not reached & broken, cycle, clash, reached & broken


def findings(graph, answer):
	loads, cycle, clash, errors = expected(graph)
	found = []
	for what, got, want in (
			("the model loads", "Model M0 (" in answer, loads),
			("a cycle is reported", "Cycle detected" in answer, cycle),
			("a repeated model name is reported", "Model already contains an imported model names" in answer, clash)):
		if got != want:
			found.append("%s: %s, expected %s" % (what, "yes" if got else "no", "yes" if want else "no"))
	for i in range(len(graph[0])):
		got = len(re.findall(r"/f%d\.use:\d+:\d+: Expected type name, found `Missing%d'\." % (i, i), answer))
		want = 1 if i in errors else 0
		if got != want:
			found.append("the error of f%d is printed %d times, expected %d" % (i, got, want))
	return found


def run_use(jar, use_home, folder, script):
	"""Everything that one USE shell prints for the commands of `script`, run in `folder`."""
	with open(os.path.join(folder, "start.use"), "w", newline="\n") as f:
		f.write("model Start\nclass S\nend\n")
	with open(os.path.join(folder, "all.cmd"), "w", newline="\n") as f:
		f.write("\n".join(script + ["exit", ""]))
	transcript = os.path.join(folder, "transcript.txt")
	with open(transcript, "w") as out:
		try:
			subprocess.run(["java", "-Djava.awt.headless=true", "-Djava.util.prefs.userRoot=" + folder,
				"-Djava.io.tmpdir=" + folder, "-jar", jar, "-H=" + use_home, "-nogui", "-nr", "start.use", "all.cmd"],
				cwd=folder, stdin=subprocess.DEVNULL, stdout=out, stderr=subprocess.STDOUT, timeout=RUN_TIMEOUT, check=False)
		except subprocess.TimeoutExpired:
			pass
	with open(transcript, encoding="utf-8", errors="replace") as f:
		return f.read()


def run_scope(jar, use_home, workdir, scope):
	"""The number of cases, how many load, and the findings of one scope. A string instead when USE could not be run."""
	folder = os.path.join(workdir, scope)
	os.makedirs(folder)
	if scope in elements.SCOPES:
		return elements.run_scope(lambda where, script: run_use(jar, use_home, where, script), folder, scope)
	graphs = list(GRAPHS[scope]())
	for g, graph in enumerate(graphs):
		write_graph(os.path.join(folder, "g%d" % g), graph)
	text = run_use(jar, use_home, folder, ["open g%d/f0.use" % g for g in range(len(graphs))])
	if "USE version" not in text:
		return "USE did not start on scope %s: %s" % (scope, text[-500:])
	answers = re.split(r"^all\.cmd> (?:open g\d+/f0\.use|exit)$", text, flags=re.MULTILINE)[1:]
	found = []
	if len(answers) != len(graphs) + 1:
		found.append("%s: USE answered %d of %d graphs, then stopped" % (scope, len(answers), len(graphs)))
	loads = 0
	for g, (graph, answer) in enumerate(zip(graphs, answers)):
		loads += "Model M0 (" in answer
		reasons = findings(graph, answer)
		if reasons:
			found.append("%s/g%d (%s): %s" % (scope, g, describe(graph), "; ".join(reasons)))
	return len(graphs), loads, found


def check(jar, use_home, keep, jobs):
	workdir = keep or tempfile.mkdtemp(prefix="verify-imports-")
	if keep and any(os.path.exists(os.path.join(keep, s)) for s in SCOPES):
		print("%s already holds a run; name a new folder" % keep, file=sys.stderr)
		return 2
	t0 = time.time()
	try:
		with concurrent.futures.ThreadPoolExecutor(jobs) as pool:
			results = list(pool.map(lambda s: run_scope(jar, use_home, workdir, s), SCOPES))
	finally:
		if not keep:
			shutil.rmtree(workdir, ignore_errors=True)
	unusable = [r for r in results if isinstance(r, str)]
	if unusable:
		print("\n".join(unusable))
		return 2
	for scope, (cases, loads, found) in zip(SCOPES, results):
		print("%s %s: %d cases, %d load, %d findings" % ("fail" if found else "ok  ", scope, cases, loads, len(found)))
		for line in found[:SHOWN]:
			print("  " + line)
		if len(found) > SHOWN:
			print("  ... %d more" % (len(found) - SHOWN))
	total = sum(r[0] for r in results)
	bad = sum(len(r[2]) for r in results)
	seconds = time.time() - t0
	if bad:
		print("FAIL %d findings over %d cases (%.0fs)" % (bad, total, seconds))
		return 1
	print("PASS %d cases (%d load, %d are refused) in %.0fs"
		% (total, sum(r[1] for r in results), total - sum(r[1] for r in results), seconds))
	return 0


def main():
	ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
	sub = ap.add_subparsers(dest="cmd", required=True)
	c = sub.add_parser("check")
	c.add_argument("--jar", default=DEFAULT_JAR)
	c.add_argument("--use-home", default=os.environ.get("USE_HOME"))
	c.add_argument("--keep", help="folder that keeps one folder per scope, with the files of each case and the transcript")
	c.add_argument("--jobs", type=int, default=min(len(SCOPES), os.cpu_count() or 1), help="scopes run at the same time")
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
