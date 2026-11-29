#!/usr/bin/env python3
"""Check that Split keeps the meaning of one call, over generated labelled bodies.

For each seed: generate a model with one labelled operation, split it with tlaops, run the
operation once in USE, run the segments in the order pc dictates until pc = 'done', and compare
the attributes and the failing postconditions. The generator follows the approach of the
verify-label-transparency skill of the USE fork.

Usage: split_check.py <USE home> <out dir> <seeds> [repeat-pre]
With repeat-pre, two postconditions may read the same e@pre, which Split does not survive.
Prints one TSV row per seed: seed, labels, segments, result (agree, differ, refused), detail.
"""
import os
import random
import re
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor

DISPATCHES = 150  # segment calls the driver tries; every generated call needs fewer

# A body is a list of nodes: ("plain", text), ("if", cond, then, els), ("while", cond, body)
# and ("label", name, node).


def has_label(n):
	if n[0] == "label":
		return True
	if n[0] == "if":
		return any(map(has_label, n[2] + n[3]))
	if n[0] == "while":
		return any(map(has_label, n[2]))
	return False


class Gen:
	def __init__(self, rng, ints, bools):
		self.r, self.ints, self.bools = rng, ints, bools
		self.locals = ["t1", "t2"]
		self.counters = []
		self.labels = []

	def atom(self):
		return self.r.choice(["self." + a for a in self.ints] + self.locals + ["k", str(self.r.randint(0, 3))])

	def iexpr(self):
		if self.r.random() < 0.5:
			return self.atom()
		return "%s %s %s" % (self.atom(), self.r.choice("+-"), self.atom())

	def cond(self):
		forms = [lambda: "%s %s %s" % (self.atom(), self.r.choice([">", "<", "=", "<>", ">="]), self.atom())]
		if self.bools:
			forms.append(lambda: self.r.choice(["", "not "]) + "self." + self.r.choice(self.bools))
		return self.r.choice(forms)()

	def plain(self):
		t = self.r.random()
		if self.bools and t < 0.25:
			b = self.r.choice(self.bools)
			return ("plain", "self.%s := %s" % (b, self.r.choice(["not self." + b, self.cond()])))
		target = self.r.choice(["self." + a for a in self.ints] + self.locals)
		return ("plain", "%s := %s" % (target, self.iexpr()))

	def seq(self, depth, size):
		return self.place_labels(self.raw(depth, size))

	def raw(self, depth, size):
		out = []
		for _ in range(size):
			kind = self.r.random()
			if depth < 2 and kind < 0.2:
				then = self.seq(depth + 1, self.r.randint(1, 2))
				els = self.seq(depth + 1, self.r.randint(1, 2)) if self.r.random() < 0.5 else []
				out.append(("if", self.cond(), then, els))
			elif depth < 2 and kind < 0.35 and len(self.counters) < 3:
				i = "i%d" % (len(self.counters) + 1)
				self.counters.append(i)
				body = self.place_labels(self.raw(depth + 1, self.r.randint(1, 3)) + [("plain", "%s := %s + 1" % (i, i))])
				out.append(("plain", "%s := 0" % i))
				out.append(("while", "%s < %d" % (i, self.r.randint(1, 2)), body))
			else:
				out.append(self.plain())
		return out

	def place_labels(self, seq):
		"""Label statements at random, within the rules Split states for a labelled body."""
		out, must = [], False
		for n in seq:
			if must or (n[0] == "while" and has_label(n)) or self.r.random() < 0.3:
				self.labels.append("L%d" % len(self.labels))
				n2 = ("label", self.labels[-1], n)
			else:
				n2 = n
			must = n[0] == "if" and has_label(n)
			out.append(n2)
		return out


def render(seq, ind):
	return ";\n".join(render_node(n, ind) for n in seq)


def render_node(n, ind):
	if n[0] == "plain":
		return ind + n[1]
	if n[0] == "label":
		return "%slabel %s:\n%s" % (ind, n[1], render_node(n[2], ind))
	if n[0] == "while":
		return "%swhile %s do\n%s\n%send" % (ind, n[1], render(n[2], ind + "  "), ind)
	els = "\n%selse\n%s" % (ind, render(n[3], ind + "  ")) if n[3] else ""
	return "%sif %s then\n%s%s\n%send" % (ind, n[1], render(n[2], ind + "  "), els, ind)


def generate(seed, repeat_pre=False):
	"""Return (model text, labels, initial values, k) for a seed."""
	r = random.Random(seed)
	attrs = [("x", "Integer")] + r.sample([("y", "Integer"), ("f", "Boolean"), ("g", "Boolean")], r.randint(1, 2))
	ints = [a for a, t in attrs if t == "Integer"]
	bools = [a for a, t in attrs if t == "Boolean"]
	g = Gen(r, ints, bools)
	body = [("plain", "t1 := self.x"), ("plain", "t2 := 0")] + g.seq(0, r.randint(3, 6))
	if not g.labels:
		p = r.randrange(len(body))
		g.labels.append("L0")
		body[p] = ("label", "L0", body[p])
	# Split runs out of memory when two postconditions read the same e@pre, so by default each
	# postcondition reads the @pre of an attribute no other one reads.
	posts, pres = [], r.sample(ints, len(ints))
	for j in range(r.randint(1, 2) if repeat_pre else len(pres) and r.randint(1, len(pres))):
		pre = r.choice(ints) if repeat_pre else pres[j]
		posts.append("p%d: self.%s %s self.%s@pre + %s" % (
			j + 1, r.choice(ints), r.choice([">=", "<=", "=", "<>"]), pre, r.choice(["k", str(r.randint(0, 2))])))
	if bools and r.random() < 0.5:
		b = r.choice(bools)
		posts.append("pb: self.%s %s self.%s@pre" % (b, r.choice(["=", "<>"]), b))
	locs = ", ".join("%s : Integer" % v for v in g.locals + g.counters)
	lines = ["-- Generated by split_check.py, seed %d." % seed, "model M%d" % seed, "", "class C", "attributes"]
	lines += ["  %s : %s" % a for a in attrs]
	lines += ["operations", "  o(k : Integer)", "  begin", "    declare %s;" % locs, render(body, "    "), "  end"]
	lines += ["  post " + p for p in posts] + ["end", ""]
	init = {a: (str(r.randint(0, 3)) if t == "Integer" else r.choice(["true", "false"])) for a, t in attrs}
	return "\n".join(lines), g.labels, init, r.randint(0, 2)


def use(home, cwd, model, cmds):
	path = os.path.join(cwd, os.path.basename(model) + ".cmd")
	with open(path, "w") as f:
		f.write("\n".join(cmds + ["exit", ""]))
	p = subprocess.run(["java", "-Djava.awt.headless=true", "-jar", os.path.join(home, "lib", "use-gui.jar"),
		"-nogui", "-nr", os.path.basename(model), path], cwd=cwd, stdin=subprocess.DEVNULL,
		stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, timeout=300)
	out = "\n".join(l for l in p.stdout.splitlines() if not l.startswith("Picked up"))
	with open(path[:-4] + ".txt", "w") as f:
		f.write(out)
	return out


def strip_posts(text):
	return "\n".join(l for l in text.splitlines() if not re.match(r"\s*post\b", l)) + "\n"


def results(out):
	return [l[3:].rsplit(" : ", 1)[0] for l in out.splitlines() if l.startswith("-> ")]


def failed_posts(out):
	names = set()
	for block in re.findall(r"postconditions? in operation call .* does not hold:\n((?:  \w+: .*\n(?:    .*\n|\n)*)+)", out + "\n"):
		names |= set(re.findall(r"^  (\w+): ", block, re.M))
	return names


def check(seed, home, out, repeat_pre):
	d = os.path.join(out, "seed-%d" % seed)
	os.makedirs(d, exist_ok=True)
	text, labels, init, k = generate(seed, repeat_pre)
	for name, t in (("m.use", text), ("m-nopost.use", strip_posts(text))):
		with open(os.path.join(d, name), "w") as f:
			f.write(t)
	with open(os.path.join(d, "m.settings"), "w") as f:
		f.write("objects C 1\ndomain Integer 0 3\nstep new C\ncalls C::o 1\n")
	gen = os.path.join(d, "gen")
	log = use(home, d, "m.use", ["tlaops %s %s" % (os.path.join(d, "m.settings"), gen)])
	row = lambda segs, res, detail: "%d\t%d\t%s\t%s\t%s" % (seed, len(labels), segs, res, detail)
	ref = re.search(r"tlaops: split refused (.*)", log)
	if ref:
		return row("-", "refused", ref.group(1))
	try:
		seg = open(os.path.join(gen, "m.segments.use")).read()
		settings = open(os.path.join(gen, "m.segments.settings")).read()
	except OSError:
		crash = re.search(r"^Exception .*$", log, re.M)
		return row("-", "error", "no segment model: " + (crash.group(0) if crash else " ".join(re.findall(r"tlaops: .*", log))))
	entry = re.search(r"^step new (\w+) call (\w+)", settings, re.M)
	ops = [entry.group(2)] + re.findall(r"^step call \w+::(\w+)", settings, re.M)
	with open(os.path.join(d, "s-nopost.use"), "w") as f:
		f.write(strip_posts(seg))
	with open(os.path.join(d, "s.use"), "w") as f:
		f.write(seg)

	setup = ["!create o : C"] + ["!o.%s := %s" % kv for kv in init.items()]
	attrs = ["?o.%s" % a for a in init]
	one = setup + ["!o.o(%d)" % k, "c"]
	dispatch = "!" + " else ".join("if c.pc = '%s' then c.%s()" % (op[len("o_"):], op) for op in ops[1:]) + " end" * (len(ops) - 1)
	split = setup + ["!create c : %s" % entry.group(1), "!c.%s(o, %d)" % (ops[0], k), "c"]
	if len(ops) > 1:
		split += [dispatch, "c"] * DISPATCHES

	o_state, s_state = use(home, d, "m-nopost.use", one + attrs), use(home, d, "s-nopost.use", split + ["?c.pc"] + attrs)
	o_post, s_post = failed_posts(use(home, d, "m.use", one)), failed_posts(use(home, d, "s.use", split))
	ov, sv = results(o_state), results(s_state)
	if len(ov) != len(init) or len(sv) != len(init) + 1:
		err = re.search(r"^.*(?:Error|rror:).*$", o_state + "\n" + s_state, re.M)
		return row(len(ops), "error", "missing values: " + (err.group(0) if err else "none"))
	diffs = []
	if sv[0] != "'done'":
		diffs.append("pc ends at " + sv[0])
	diffs += ["%s: %s vs %s" % (a, x, y) for a, x, y in zip(init, ov, sv[1:]) if x != y]
	if o_post != s_post:
		diffs.append("failing posts %s vs %s" % (sorted(o_post), sorted(s_post)))
	detail = "; ".join(diffs) or "attributes %s, failing posts %s" % (" ".join(ov), sorted(o_post) or "none")
	return row(len(ops), "differ" if diffs else "agree", detail)


def main():
	home, out, n = sys.argv[1], sys.argv[2], int(sys.argv[3])
	repeat_pre = sys.argv[4:] == ["repeat-pre"]
	os.makedirs(out, exist_ok=True)
	with ThreadPoolExecutor(max_workers=4) as pool:
		rows = list(pool.map(lambda s: check(s, home, os.path.abspath(out), repeat_pre), range(1, n + 1)))
	print("seed\tlabels\tsegments\tresult\tdetail")
	for r in rows:
		print(r)


if __name__ == "__main__":
	main()
