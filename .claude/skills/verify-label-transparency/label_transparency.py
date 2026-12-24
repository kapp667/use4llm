"""Check that SOIL labels change nothing in USE.

For each seed, generate a small USE model, a copy of it with `label L:` put
before random statements, and a scenario that calls the operations and
prints the state. Run both models with the scenario through USE and compare
the output. Any difference is a counterexample.

    python3 -I label_transparency.py check [--seeds N] [--first S] [--jar J] [--use-home H]
    python3 -I label_transparency.py generate SEED DIR
"""

import argparse
import concurrent.futures
import difflib
import os
import random
import re
import shutil
import subprocess
import sys
import tempfile
import time

REPO = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", ".."))
DEFAULT_JAR = os.path.join(REPO, "use-gui", "target", "use-gui.jar")

# A statement is a tuple whose first item names its kind:
#   ("set", target, expr)        target := expr, target is a local or self.attr
#   ("new", local)               local := new D
#   ("call", local, op, expr)    local := self.op(expr), only to an earlier op
#   ("if", cond, then, else)     then and else are lists of statements
#   ("while", counter, bound, body)
# Labels map the preorder position of a statement in its operation body to a label name.

ATTRS = ["a", "b"]
INT_LOCALS = ["t0", "t1"]


class Gen:
	def __init__(self, rng, op_index, int_reads):
		self.rng = rng
		self.op_index = op_index
		self.int_reads = int_reads
		self.counters = 0

	def expr(self, depth=0):
		r = self.rng.random()
		if depth >= 2 or r < 0.4:
			return self.rng.choice(self.int_reads + [str(self.rng.randint(-2, 5))])
		op = self.rng.choice(["+", "-", "*"])
		return "(" + self.expr(depth + 1) + " " + op + " " + self.expr(depth + 1) + ")"

	def cond(self):
		r = self.rng.random()
		if r < 0.2:
			return "self.flag"
		if r < 0.3:
			return "not self.flag"
		return self.expr(1) + " " + self.rng.choice(["<", "<=", "=", "<>"]) + " " + self.expr(1)

	def stmt(self, depth):
		r = self.rng.random()
		if depth < 2 and r < 0.15:
			return ("if", self.cond(), self.body(depth + 1), self.body(depth + 1) if self.rng.random() < 0.6 else [])
		if depth < 2 and r < 0.27 and self.counters < 2:
			counter = "i" + str(self.counters)
			self.counters += 1
			return ("while", counter, self.rng.randint(0, 3), self.body(depth + 1))
		if r < 0.35:
			return ("new", "d")
		if r < 0.42:
			return ("set", "d.v", self.expr())
		if r < 0.47:
			return ("set", "self.flag", self.cond())
		if r < 0.55 and self.op_index > 0:
			return ("call", self.rng.choice(INT_LOCALS), "op" + str(self.rng.randrange(self.op_index)), self.expr())
		if r < 0.65:
			return ("set", "result", self.expr())
		target = self.rng.choice(["self." + a for a in ATTRS] + INT_LOCALS)
		return ("set", target, self.expr())

	def body(self, depth):
		return [self.stmt(depth) for _ in range(self.rng.randint(1, 3 if depth else 5))]


def walk(stmts):
	for s in stmts:
		yield s
		if s[0] == "if":
			yield from walk(s[2])
			yield from walk(s[3])
		elif s[0] == "while":
			yield from walk(s[3])


def render(stmts, labels, indent, pos):
	"""SOIL text of a statement list. `pos` holds the preorder position of the next statement."""
	lines = []
	for k, s in enumerate(stmts):
		sep = ";" if k < len(stmts) - 1 else ""
		prefix = "label " + labels[pos[0]] + ": " if pos[0] in labels else ""
		pos[0] += 1
		pad = "  " * indent
		kind = s[0]
		if kind == "set":
			lines.append(pad + prefix + s[1] + " := " + s[2] + sep)
		elif kind == "new":
			lines.append(pad + prefix + s[1] + " := new D" + sep)
		elif kind == "call":
			lines.append(pad + prefix + s[1] + " := self." + s[2] + "(" + s[3] + ")" + sep)
		elif kind == "if":
			lines.append(pad + prefix + "if " + s[1] + " then")
			lines += render(s[2], labels, indent + 1, pos)
			if s[3]:
				lines.append(pad + "else")
				lines += render(s[3], labels, indent + 1, pos)
			lines.append(pad + "end" + sep)
		elif kind == "while":
			# The generated body never writes the counter, so the loop runs at most bound times.
			lines.append(pad + s[1] + " := 0;")
			lines.append(pad + prefix + "while " + s[1] + " < " + str(s[2]) + " do")
			body = render(s[3], labels, indent + 1, pos)
			body[-1] += ";"
			lines += body + [pad + "  " + s[1] + " := " + s[1] + " + 1"]
			lines.append(pad + "end" + sep)
	return lines


def generate(seed):
	"""Return (plain model, labelled model, scenario, number of labels) for a seed."""
	rng = random.Random(seed)
	ops = []
	for i in range(rng.randint(2, 4)):
		gen = Gen(rng, i, ["x", "self.a", "self.b"] + INT_LOCALS)
		body = [("set", t, str(rng.randint(0, 3))) for t in INT_LOCALS] + [("new", "d")] + gen.body(0)
		# Without a result on exit USE drops the shell variables, which would end the scenario early.
		body.append(("set", "result", gen.expr()))
		pre = "x >= " + str(rng.randint(-3, 1))
		post = rng.choice([
			"self.a >= " + str(rng.randint(-20, 0)),
			"result <> " + str(rng.randint(0, 4)),
			"self.b >= self.b@pre - " + str(rng.randint(0, 6)),
			"true",
		])
		ops.append((i, body, pre, post))

	def model(labelled):
		out = ["model M", "", "class D", "attributes", "  v : Integer", "end", "",
			"class C", "attributes", "  a : Integer", "  b : Integer", "  flag : Boolean", "operations"]
		count = 0
		for i, body, pre, post in ops:
			labels = {}
			if labelled:
				size = len(list(walk(body)))
				for n, p in enumerate(rng.sample(range(size), rng.randint(1, size))):
					labels[p] = "L" + str(n)
				count += len(labels)
			out.append("  op" + str(i) + "(x : Integer) : Integer")
			out.append("  begin")
			out.append("    declare t0 : Integer, t1 : Integer, i0 : Integer, i1 : Integer, d : D;")
			out += render(body, labels, 2, [0])
			out.append("  end")
			out.append("  pre p" + str(i) + ": " + pre)
			out.append("  post q" + str(i) + ": " + post)
		out.append("end")
		return "\n".join(out) + "\n", count

	plain, _ = model(False)
	labelled, count = model(True)

	script = ["!create c1, c2 : C"]
	for obj in ["c1", "c2"]:
		script.append("!" + obj + ".a := " + str(rng.randint(-2, 3)))
		script.append("!" + obj + ".b := " + str(rng.randint(-2, 3)))
		script.append("!" + obj + ".flag := " + rng.choice(["true", "false"]))
	dump = ("?Sequence{c1, c2}->collect(o | Tuple{a = o.a, b = o.b, flag = o.flag})",
		"?D.allInstances()->collect(o | Tuple{o = o, v = o.v})")
	for k in range(rng.randint(4, 8)):
		obj = rng.choice(["c1", "c2"])
		script.append("!r" + str(k) + " := " + obj + ".op" + str(rng.randrange(len(ops))) + "(" + str(rng.randint(-2, 4)) + ")")
		# A failed pre- or postcondition pauses the shell until it reads `c`. Unpaused, `c` is an unknown command.
		script.append("c")
		script.append("?r" + str(k))
		script += dump
	script.append("quit")
	return plain, labelled, "\n".join(script) + "\n", count


def run_use(jar, home, model_path, script_path):
	scratch = os.path.dirname(os.path.abspath(model_path))
	proc = subprocess.run(
		["java", "-Djava.util.prefs.userRoot=" + scratch, "-Djava.io.tmpdir=" + scratch, "-jar", jar, "-H=" + home, "-nogui", "-nr", model_path, script_path],
		stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=120)
	out = proc.stdout + proc.stderr
	lines = [l for l in out.splitlines() if not l.startswith("Picked up")]
	# Labels move the columns of later tokens, so positions in messages are not compared.
	return [re.sub(r":\d+:\d+", ":LINE:COL", l) for l in lines]


def check_seed(seed, jar, home, keep_dir):
	plain, labelled, script, count = generate(seed)
	work = tempfile.mkdtemp(prefix="label-seed-" + str(seed) + "-", dir=keep_dir)
	results = []
	for name, text in (("plain", plain), ("labelled", labelled)):
		os.makedirs(os.path.join(work, name))
		model_path = os.path.join(work, name, "model.use")
		script_path = os.path.join(work, name, "scenario.cmd")
		with open(model_path, "w") as f:
			f.write(text)
		with open(script_path, "w") as f:
			f.write(script)
		results.append(run_use(jar, home, model_path, script_path))
	plain_out, labelled_out = results
	diff = list(difflib.unified_diff(plain_out, labelled_out, "plain", "labelled", lineterm=""))
	loaded = any(l.startswith("-> ") for l in plain_out)
	calls = [k for k, l in enumerate(plain_out) if re.fullmatch(r"scenario\.cmd> \?r\d+", l)]
	returned = sum(1 for k in calls if k + 1 < len(plain_out) and plain_out[k + 1].startswith("-> "))
	tally = (count, len(calls), returned)
	if diff or not loaded:
		return seed, work, tally, diff, loaded
	shutil.rmtree(work)
	return seed, None, tally, [], True


def cmd_check(args):
	jar = os.path.abspath(args.jar)
	home = os.path.abspath(args.use_home or os.environ.get("USE_HOME", ""))
	if not os.path.isfile(jar):
		print("missing input: " + jar, file=sys.stderr)
		sys.exit(2)
	if not os.path.isdir(os.path.join(home, "etc")):
		print("missing input: a USE home with etc/ at '" + home + "'; pass --use-home or set USE_HOME", file=sys.stderr)
		sys.exit(2)
	keep_dir = tempfile.mkdtemp(prefix="label-transparency-")
	seeds = range(args.first, args.first + args.seeds)
	start = time.time()
	labels = calls = returned = 0
	with concurrent.futures.ThreadPoolExecutor(max_workers=args.jobs) as pool:
		for seed, work, (count, n_calls, n_returned), diff, loaded in pool.map(
				lambda s: check_seed(s, jar, home, keep_dir), seeds):
			labels += count
			calls += n_calls
			returned += n_returned
			if not loaded:
				print("GENERATOR ERROR seed " + str(seed) + ": the plain model did not run; files in " + work)
				sys.exit(2)
			if diff:
				print("FAIL seed " + str(seed) + " (" + str(count) + " labels); files in " + work)
				print("\n".join(diff))
				sys.exit(1)
	shutil.rmtree(keep_dir)
	print("PASS " + str(args.seeds) + " seeds from " + str(args.first) + ", " + str(labels) + " labels, "
		+ str(returned) + " of " + str(calls) + " calls returned a value, the rest failed alike, "
		+ str(round(time.time() - start)) + "s")


def cmd_generate(args):
	plain, labelled, script, count = generate(args.seed)
	os.makedirs(args.dir, exist_ok=True)
	for name, text in (("plain.use", plain), ("labelled.use", labelled), ("scenario.cmd", script)):
		with open(os.path.join(args.dir, name), "w") as f:
			f.write(text)
	print(str(count) + " labels written to " + args.dir)


def main():
	parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
	sub = parser.add_subparsers(dest="cmd", required=True)
	check = sub.add_parser("check")
	check.add_argument("--seeds", type=int, default=150)
	check.add_argument("--first", type=int, default=1)
	check.add_argument("--jar", default=DEFAULT_JAR)
	check.add_argument("--use-home")
	check.add_argument("--jobs", type=int, default=os.cpu_count() or 2)
	check.set_defaults(func=cmd_check)
	gen = sub.add_parser("generate")
	gen.add_argument("seed", type=int)
	gen.add_argument("dir")
	gen.set_defaults(func=cmd_generate)
	args = parser.parse_args()
	args.func(args)


if __name__ == "__main__":
	main()
