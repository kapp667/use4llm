"""Check the promise of the SOIL statement `assert cond [, 'msg']` in USE.

For each seed, generate a small USE model and a scenario that calls its operations and prints the state
before and after every call. Build four variants of the model and run each through the real shell.

    plain  the model as generated.
    good   the plain model with asserts whose condition is true, put before random statements.
    bad    the plain model with one assert per operation whose condition is false or undefined, put
           before a random statement, which may sit inside an `if` or a `while`.
    probe  the plain model with `uN.v := 0` at the place of each bad assert, where `uN` is a local that
           the operation never assigns. It fails with the existing error "The value of expression `uN'
           is undefined." and so shows, without the assert, whether the run reaches that place.

Promise 1: the output of `good` equals the output of `plain`.
Promise 2: the output of `bad` equals the output of `probe` once each probe error is replaced by the
assertion error that the operation must give, and the state of every object after a failed call equals
the state before it.

    python3 -I assert_transparency.py check [--seeds N] [--first S] [--jar J] [--use-home H]
    python3 -I assert_transparency.py generate SEED DIR
"""

import argparse
import concurrent.futures
import difflib
import importlib.util
import os
import random
import re
import shutil
import subprocess
import sys
import tempfile
import time

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
DEFAULT_JAR = os.path.join(REPO, "use-gui", "target", "use-gui.jar")

sys.dont_write_bytecode = True

# The model generator of the label check is reused, so that both checks stay on the same statements.
_spec = importlib.util.spec_from_file_location(
	"label_transparency", os.path.join(HERE, "..", "verify-label-transparency", "label_transparency.py"))
label_transparency = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(label_transparency)
Gen = label_transparency.Gen
walk = label_transparency.walk
INT_LOCALS = label_transparency.INT_LOCALS

# Conditions that hold in every state the scenario reaches, also when an attribute or a local is undefined,
# which a nested call can cause. The argument `x` is always defined.
TRUE_CONDITIONS = ["true", "self.a = self.a", "x = x", "t0 = t0", "x + 1 > x", "self.flag = self.flag",
	"(self.b.oclIsUndefined() or self.b + 0 = self.b)", "(t1.oclIsUndefined() or t1 - t1 = 0)"]
# (source text, text USE prints) of conditions that are false.
FALSE_CONDITIONS = [("false", "false"), ("self.a <> self.a", "(self.a <> self.a)"),
	("x < x", "(x < x)"), ("x > x + 1", "(x > (x + 1))")]
MESSAGES = [None, None, "m", "state is wrong", "it's a quote"]


def message_source(message):
	return "" if message is None else ", '" + message.replace("'", "\\'") + "'"


def insert_before(stmts, plan, counter):
	"""Copy of a statement list with plan[p] put before the statement at preorder position p."""
	out = []
	for s in stmts:
		p = counter[0]
		counter[0] += 1
		out += plan.get(p, [])
		if s[0] == "if":
			s = ("if", s[1], insert_before(s[2], plan, counter), insert_before(s[3], plan, counter))
		elif s[0] == "while":
			s = ("while", s[1], s[2], insert_before(s[3], plan, counter))
		out.append(s)
	return out


def render(stmts, indent):
	"""SOIL text of a statement list. Kinds as in label_transparency, plus ("assert", cond, msg) and ("probe", local)."""
	lines = []
	for k, s in enumerate(stmts):
		sep = ";" if k < len(stmts) - 1 else ""
		pad = "  " * indent
		kind = s[0]
		if kind == "set":
			lines.append(pad + s[1] + " := " + s[2] + sep)
		elif kind == "new":
			lines.append(pad + s[1] + " := new D" + sep)
		elif kind == "call":
			lines.append(pad + s[1] + " := self." + s[2] + "(" + s[3] + ")" + sep)
		elif kind == "assert":
			lines.append(pad + "assert " + s[1] + message_source(s[2]) + sep)
		elif kind == "probe":
			lines.append(pad + s[1] + ".v := 0" + sep)
		elif kind == "if":
			lines.append(pad + "if " + s[1] + " then")
			lines += render(s[2], indent + 1)
			if s[3]:
				lines.append(pad + "else")
				lines += render(s[3], indent + 1)
			lines.append(pad + "end" + sep)
		elif kind == "while":
			lines.append(pad + s[1] + " := 0;")
			lines.append(pad + "while " + s[1] + " < " + str(s[2]) + " do")
			body = render(s[3], indent + 1)
			body[-1] += ";"
			lines += body + [pad + "  " + s[1] + " := " + s[1] + " + 1"]
			lines.append(pad + "end" + sep)
	return lines


DUMP = ("?Sequence{c1, c2}->collect(o | Tuple{a = o.a, b = o.b, flag = o.flag})",
	"?D.allInstances()->collect(o | Tuple{o = o, v = o.v})")


def generate(seed):
	"""Return (models, scenario, expected, counts) for a seed.

	models maps a variant name to its text. expected maps a probe local such as "u1" to the lines of the
	assertion error that the bad assert of that operation gives. counts holds the number of true asserts
	and of bad asserts."""
	rng = random.Random(seed)
	ops = []
	for i in range(rng.randint(2, 4)):
		gen = Gen(rng, i, ["x", "self.a", "self.b"] + INT_LOCALS)
		body = [("set", t, str(rng.randint(0, 3))) for t in INT_LOCALS] + [("new", "d")] + gen.body(0)
		body.append(("set", "result", gen.expr()))
		pre = "x >= " + str(rng.randint(-3, 1))
		post = rng.choice([
			"self.a >= " + str(rng.randint(-20, 0)),
			"result <> " + str(rng.randint(0, 4)),
			"self.b >= self.b@pre - " + str(rng.randint(0, 6)),
			"true",
		])
		ops.append((i, body, pre, post))

	good_plan, bad_plan, probe_plan, expected = {}, {}, {}, {}
	true_count = 0
	for i, body, _, _ in ops:
		size = len(list(walk(body)))
		good = {}
		for p in rng.sample(range(size), rng.randint(1, min(size, 4))):
			good[p] = [("assert", rng.choice(TRUE_CONDITIONS), rng.choice(MESSAGES))
				for _ in range(rng.randint(1, 2))]
			true_count += len(good[p])
		good_plan[i] = good
		# The bad assert goes before a random statement. Its place may not run in a given call.
		p = rng.randrange(size)
		local = "u" + str(i)
		message = rng.choice(MESSAGES)
		if rng.random() < 0.3:
			text = "(" + local + ".v > 0)"
			bad_plan[i] = {p: [("assert", local + ".v > 0", message)]}
			expected[local] = ["Error: Assertion `" + text + "' is undefined."]
		else:
			source, printed = rng.choice(FALSE_CONDITIONS)
			bad_plan[i] = {p: [("assert", source, message)]}
			expected[local] = ["Error: Assertion `" + printed + "' is false."]
		if message is not None:
			expected[local].append("  " + message)
		probe_plan[i] = {p: [("probe", local)]}

	locals_ = ", ".join(["t0 : Integer", "t1 : Integer", "i0 : Integer", "i1 : Integer", "d : D"]
		+ ["u" + str(i) + " : D" for i in range(len(ops))])

	def model(plans):
		out = ["model M", "", "class D", "attributes", "  v : Integer", "end", "",
			"class C", "attributes", "  a : Integer", "  b : Integer", "  flag : Boolean", "operations"]
		for i, body, pre, post in ops:
			stmts = insert_before(body, plans[i], [0]) if plans else body
			out.append("  op" + str(i) + "(x : Integer) : Integer")
			out.append("  begin")
			out.append("    declare " + locals_ + ";")
			out += render(stmts, 2)
			out.append("  end")
			out.append("  pre p" + str(i) + ": " + pre)
			out.append("  post q" + str(i) + ": " + post)
		out.append("end")
		return "\n".join(out) + "\n"

	models = {"plain": model(None), "good": model(good_plan), "bad": model(bad_plan), "probe": model(probe_plan)}

	script = ["!create c1, c2 : C"]
	for obj in ["c1", "c2"]:
		script.append("!" + obj + ".a := " + str(rng.randint(-2, 3)))
		script.append("!" + obj + ".b := " + str(rng.randint(-2, 3)))
		script.append("!" + obj + ".flag := " + rng.choice(["true", "false"]))
	for k in range(rng.randint(6, 10)):
		obj = rng.choice(["c1", "c2"])
		script += DUMP
		script.append("!r" + str(k) + " := " + obj + ".op" + str(rng.randrange(len(ops))) + "(" + str(rng.randint(-2, 4)) + ")")
		# A failed pre- or postcondition pauses the shell until it reads `c`. Unpaused, `c` is an unknown command.
		script.append("c")
		script.append("info opstack")
		script.append("?r" + str(k))
		script += DUMP
	script.append("quit")
	return models, "\n".join(script) + "\n", expected, (true_count, len(ops))


def run_use(jar, home, model_path, script_path):
	scratch = os.path.dirname(os.path.abspath(model_path))
	proc = subprocess.run(
		["java", "-Djava.util.prefs.userRoot=" + scratch, "-Djava.io.tmpdir=" + scratch, "-jar", jar, "-H=" + home, "-nogui", "-nr", model_path, script_path],
		stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, timeout=120)
	out = proc.stdout
	lines = [l for l in out.splitlines() if not l.startswith("Picked up")]
	# An assert moves the columns and lines of later tokens, so positions in messages are not compared.
	return [re.sub(r":\d+:\d+", ":LINE:COL", l) for l in lines]


PROMPT = "scenario.cmd> "


def blocks(lines):
	"""Split a transcript into (command, output lines) pairs."""
	out = []
	for l in lines:
		if l.startswith(PROMPT):
			out.append((l[len(PROMPT):], []))
		elif out:
			out[-1][1].append(l)
	return out


def probe_to_assert(lines, expected):
	"""Replace each probe error by the assertion error that its operation must give."""
	out = []
	for l in lines:
		m = re.fullmatch(r"Error: The value of expression `(u\d+)' is undefined\.", l)
		out += expected[m.group(1)] if m and m.group(1) in expected else [l]
	return out


def diff_lines(a, b, na, nb):
	return list(difflib.unified_diff(a, b, na, nb, lineterm=""))


def check_state(bad_lines, expected):
	"""Promise 2, read from the bad run alone: a failed call leaves the state it found.

	Returns (problems, number of calls that failed on an assert, number that ran on)."""
	problems = []
	bl = blocks(bad_lines)
	messages = {l for lines in expected.values() for l in lines if l.startswith("Error: Assertion")}
	failed = 0
	for idx, (cmd, out) in enumerate(bl):
		if not re.fullmatch(r"!r\d+ := c\d\.op\d+\(-?\d+\)", cmd):
			continue
		if not any(l in messages for l in out):
			continue
		failed += 1
		before = [bl[idx - 2][1], bl[idx - 1][1]]
		after = [bl[idx + 4][1], bl[idx + 5][1]]
		if before != after:
			problems.append("state changed by the failed call `" + cmd + "`:\n  before " + repr(before) + "\n  after  " + repr(after))
		if bl[idx + 2][0] != "info opstack" or bl[idx + 2][1] != ["no active operations."]:
			problems.append("the call `" + cmd + "` stayed on the operation stack: " + repr(bl[idx + 2][1]))
		if not out[0].startswith("Error: Assertion") or any(not l.startswith("  ") for l in out[1:]):
			problems.append("the call `" + cmd + "` printed more than the assertion error: " + repr(out))
	return problems, failed


def check_seed(seed, jar, home, keep_dir):
	models, script, expected, (true_count, op_count) = generate(seed)
	work = tempfile.mkdtemp(prefix="assert-seed-" + str(seed) + "-", dir=keep_dir)
	runs = {}
	for name, text in models.items():
		os.makedirs(os.path.join(work, name))
		model_path = os.path.join(work, name, "model.use")
		script_path = os.path.join(work, name, "scenario.cmd")
		with open(model_path, "w") as f:
			f.write(text)
		with open(script_path, "w") as f:
			f.write(script)
		runs[name] = run_use(jar, home, model_path, script_path)
	plain, good, bad, probe = runs["plain"], runs["good"], runs["bad"], runs["probe"]

	problems = []
	loaded = any(l.startswith("-> ") for l in plain) and any(l.startswith("-> ") for l in probe)
	if not loaded:
		return seed, work, None, ["GENERATOR ERROR: the plain or the probe model did not run"], False
	d = diff_lines(plain, good, "plain", "good")
	if d:
		problems.append("promise 1 broken: true asserts changed the output\n" + "\n".join(d))
	want = probe_to_assert(probe, expected)
	d = diff_lines(want, bad, "expected (probe with assertion errors)", "bad")
	if d:
		problems.append("promise 2 broken: the output with false or undefined asserts differs from the expected one\n" + "\n".join(d))
	state_problems, failed = check_state(bad, expected)
	problems += ["promise 2 broken: " + p for p in state_problems]
	reached = sum(1 for l in probe if re.fullmatch(r"Error: The value of expression `u\d+' is undefined\.", l))
	calls = [k for k, l in enumerate(plain) if re.fullmatch(PROMPT + r"\?r\d+", l)]
	returned = sum(1 for k in calls if k + 1 < len(plain) and plain[k + 1].startswith("-> "))
	tally = {"true_asserts": true_count, "bad_asserts": op_count, "calls": len(calls), "plain_returned": returned,
		"probe_reached": reached, "assert_failed": failed,
		"undefined": sum(1 for l in bad if re.fullmatch(r"Error: Assertion .* is undefined\.", l)),
		"false": sum(1 for l in bad if re.fullmatch(r"Error: Assertion .* is false\.", l))}
	if problems:
		return seed, work, tally, problems, True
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
	keep_dir = tempfile.mkdtemp(prefix="assert-transparency-")
	seeds = range(args.first, args.first + args.seeds)
	start = time.time()
	total = {}
	with concurrent.futures.ThreadPoolExecutor(max_workers=args.jobs) as pool:
		for seed, work, tally, problems, loaded in pool.map(lambda s: check_seed(s, jar, home, keep_dir), seeds):
			if not loaded:
				print("GENERATOR ERROR seed " + str(seed) + ": " + problems[0] + "; files in " + work)
				sys.exit(2)
			for k, v in tally.items():
				total[k] = total.get(k, 0) + v
			if problems:
				print("FAIL seed " + str(seed) + "; files in " + work)
				print("\n".join(problems))
				sys.exit(1)
	if total["assert_failed"] == 0 or total["true_asserts"] == 0:
		print("GENERATOR ERROR: no assert failed or no true assert ran in " + str(args.seeds) + " seeds")
		sys.exit(2)
	shutil.rmtree(keep_dir)
	print("PASS " + str(args.seeds) + " seeds from " + str(args.first) + ", " + str(total["true_asserts"]) + " true asserts, "
		+ str(total["bad_asserts"]) + " false or undefined asserts, " + str(total["calls"]) + " calls, "
		+ str(total["assert_failed"]) + " calls failed on an assert (" + str(total["false"]) + " false, "
		+ str(total["undefined"]) + " undefined), "
		+ str(round(time.time() - start)) + "s")


def cmd_generate(args):
	models, script, expected, _ = generate(args.seed)
	os.makedirs(args.dir, exist_ok=True)
	for name, text in models.items():
		with open(os.path.join(args.dir, name + ".use"), "w") as f:
			f.write(text)
	with open(os.path.join(args.dir, "scenario.cmd"), "w") as f:
		f.write(script)
	print("four models and the scenario written to " + args.dir)


def main():
	parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
	sub = parser.add_subparsers(dest="cmd", required=True)
	check = sub.add_parser("check")
	check.add_argument("--seeds", type=int, default=100)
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
