"""Check that the slice of a model that the TLA+ plugin generates is included in the full model (n-8) and that every element of the model has one status (n-9).

Usage: python3 -I slice_check.py <USE home> <plugin jar> <tla2tools.jar> [--keep DIR] [--family-only | --corpus-only]

The USE home is the Bazel-built one, for instance bazel-bin/use-assembly/use_home. The plugin jar is the one that runs
in it. The check copies the home with that jar through the verify-tla-plugin skill's use-home.sh. It prints one line
with the result and exits 0 on PASS, 1 on FAIL and 2 when the environment is wrong.
"""
import collections
import concurrent.futures as cf
import json
import os
import re
import subprocess
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parents[3]
USE_HOME_SH = REPO / ".claude/skills/verify-tla-plugin/scripts/use-home.sh"
METRICS = REPO / "docs/proof-chain/metrics"
JOBS = 4
FINDINGS_SHOWN = int(os.environ.get("SLICE_FINDINGS", "60"))
USE_TIMEOUT_S = 300
TLC_TIMEOUT_S = 120
SELF_MODEL = "plugins/TlaPlugin/model/tla-plugin.use"

# ---- The family: one class with an Integer and a Real attribute --------------------------------------------------


class Op:
	"""A settings step of the family. reads_real is true when its precondition or its body reads the Real attribute."""

	def __init__(self, name, body, pre, reads_real, params=""):
		self.name, self.body, self.pre, self.reads_real, self.params = name, body, pre, reads_real, params

	def text(self):
		pre = f"\n  pre {self.pre[0]}: {self.pre[1]}" if self.pre else ""
		return f'  @tla(step="call")\n  {self.name}({self.params})\n  begin\n    {self.body}\n  end{pre}\n'


class Inv:
	def __init__(self, name, expr, reads_real):
		self.name, self.expr, self.reads_real = name, expr, reads_real


OPS = [
	Op("tick", "self.n := self.n + 1", ("below", "self.n < 3"), False),
	Op("zero", "self.n := 0", None, False),
	Op("boost", "self.n := 5", ("rich", "self.r > 1.0"), True),
	Op("drift", "self.r := self.r + 0.5", None, True),
	# `a` sorts before `up`, so the declaration order (up, a) differs from the alphabetical and the hash order.
	Op("pick", "self.n := if up then 5 else 1 endif", None, False, "up : Boolean, a : Boolean"),
]
INV_SETS = [
	[],
	[Inv("Small", "self.n <= 6", False)],
	[Inv("Small", "self.n <= 6", False), Inv("Pos", "self.r >= 0.0", True)],
	[Inv("Mixed", "self.n <= 6 or self.r >= 0.0", True)],
]
HEAD = '@tla(domain_Integer="0..8", invariants="every-state")\nmodel Slice\n\n@tla(objects="1", step="new")\nclass Counter\nattributes\n  n : Integer init: 0\n  r : Real init: 0.0\noperations\n'


def family_cases():
	for mask in range(1 << len(OPS)):
		ops = [o for i, o in enumerate(OPS) if mask >> i & 1]
		for k, invs in enumerate(INV_SETS):
			yield "ops=" + ",".join(o.name for o in ops) + f" invs={k}", ops, invs


def family_text(ops, invs):
	text = HEAD + "".join(o.text() for o in ops) + "end\n"
	if invs:
		text += "\nconstraints\n" + "".join(f"context Counter inv {i.name}: {i.expr}\n" for i in invs)
	return text


def family_expected(ops, invs):
	"""The status the family's own definition gives each element: an element that reads the Real attribute is removed."""
	want = {("class", "Counter"): "translated", ("attribute", "Counter::n"): "translated", ("attribute", "Counter::r"): "removed"}
	for o in ops:
		want[("operation", f"Counter::{o.name}")] = "removed" if o.reads_real else "translated"
	for i in invs:
		want[("invariant", f"Counter::{i.name}")] = "removed" if i.reads_real else "translated"
	return want


# ---- Two elements that print one qualified name ------------------------------------------------------------------

# An invariant prints as `Class::name`, exactly as an attribute or an operation of that class does. Each model has a
# removed invariant (or operation) and a translated element of the same printed name, and the rest must reach TLC.
COLLIDE_HEAD = '@tla(domain_Integer="0..5", invariants="every-state")\nmodel Collide\n\n@tla(objects="1", step="new")\nclass Counter\nattributes\n  n : Integer init: 0\noperations\n'
COLLIDE_TICK = '  @tla(step="call")\n  tick()\n  begin\n    self.n := self.n + 1\n  end\n  pre below: self.n < 3\n'
COLLISIONS = [
	("collide-attribute", COLLIDE_HEAD + COLLIDE_TICK + "end\n\nconstraints\ncontext Counter inv n: self.n * 1.0 <= 4.0\ncontext Counter inv Small: self.n <= 4\n",
		{("attribute", "Counter::n"): "translated", ("invariant", "Counter::n"): "removed", ("invariant", "Counter::Small"): "translated",
			("operation", "Counter::tick"): "translated"}),
	("collide-operation", COLLIDE_HEAD + COLLIDE_TICK + "  post up: self.n = self.n@pre + 1\n" + COLLIDE_TICK.replace("tick", "bump").replace("< 3", "< 2")
		+ "end\n\nconstraints\ncontext Counter inv tick: self.n <= 4\n",
		{("operation", "Counter::tick"): "removed", ("operation", "Counter::bump"): "translated", ("invariant", "Counter::tick"): "translated"}),
]


# ---- Running USE and TLC ---------------------------------------------------------------------------------------


def use(home, folder, source, commands, quiet=False):
	"""Runs the USE shell on `source` with `commands` in `folder`, and returns its transcript and exit status."""
	folder = Path(folder)
	(folder / "cmds.cmd").write_text(commands, encoding="utf-8")
	cmd = ["java", f"-Djava.util.prefs.userRoot={folder}", f"-Djava.io.tmpdir={folder}", "-jar", str(Path(home) / "lib/use-gui.jar"),
		f"-H={home}", "-nogui", "-nr", *(["-q"] if quiet else []), str(source), "cmds.cmd"]
	p = subprocess.run(cmd, cwd=folder, stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=USE_TIMEOUT_S, check=False)
	return p.stdout + p.stderr, p.returncode


def tlc_graph(folder, tlc_jar):
	"""TLC alone on the generated spec of `folder/out`, with the labelled graph dump. Returns (dot text or None, note)."""
	out = Path(folder) / "out"
	specs = [p for p in out.glob("*.tla") if "_TTrace_" not in p.name]
	if len(specs) != 1 or not specs[0].with_suffix(".cfg").exists():
		return None, "no generated spec"
	dot = Path(folder) / "graph.dot"
	cmd = ["java", "-cp", str(tlc_jar), "tlc2.TLC", "-workers", "1", "-metadir", str(Path(folder) / "meta"), "-config",
		str(specs[0].with_suffix(".cfg")), "-dump", "dot,actionlabels", str(dot), str(specs[0])]
	try:
		p = subprocess.run(cmd, cwd=folder, stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=TLC_TIMEOUT_S, check=False)
	except subprocess.TimeoutExpired:
		return None, "TLC timed out"
	if not dot.exists():
		return None, "TLC wrote no graph: " + " ".join(p.stdout.split("\n")[-4:])[:200]
	return dot.read_text(encoding="utf-8"), ""


# ---- n-9: one status for each element ----------------------------------------------------------------------------

KINDS = {"class", "attribute", "operation", "invariant", "association"}
STATUSES = {"translated", "omitted", "removed"}


def split_top(text):
	"""Splits `text` at the commas that are outside quotes and brackets."""
	parts, depth, quoted, last = [], 0, False, 0
	for i, ch in enumerate(text):
		if ch == '"' and text[i - 1:i] != "\\":
			quoted = not quoted
		elif not quoted and ch in "([{<":
			depth += 1
		elif not quoted and ch in ")]}>":
			depth -= 1
		elif not quoted and ch == "," and depth == 0:
			parts.append(text[last:i].strip())
			last = i + 1
	return [p for p in [*parts, text[last:].strip()] if p]


def info_elements(transcript):
	"""The classes, attributes, operations, invariants and associations that USE's `info model` lists."""
	return info_model(transcript)[0]


def info_model(transcript):
	"""(elements, arity): the elements that `info model` lists, and the number of parameters of each operation, by `Class::op`."""
	elements, arity, cls, section = set(), {}, None, None
	for line in transcript.splitlines():
		if m := re.match(r"^(?:abstract\s+)?class\s+(\w+)", line):
			cls, section = m.group(1), None
			elements.add(("class", cls))
		elif m := re.match(r"^(?:association|composition|aggregation|associationclass)\s+(\w+)\s+between", line):
			cls, section = None, None
			elements.add(("association", m.group(1)))
		elif m := re.match(r"^context\s+(?:\w+\s*:\s*)?(\w+)\s+inv\s+(\w+)\s*:", line):
			elements.add(("invariant", f"{m.group(1)}::{m.group(2)}"))
		elif line.strip() in ("attributes", "operations"):
			section = line.strip()
		elif line.startswith(("end", "constraints")):
			section = None
		elif cls and section == "attributes" and (m := re.match(r"^  (\w+)\s*:", line)):
			elements.add(("attribute", f"{cls}::{m.group(1)}"))
		elif cls and section == "operations" and (m := re.match(r"^  (\w+)\((.*?)\)\s*(?::.*)?$", line)):
			elements.add(("operation", f"{cls}::{m.group(1)}"))
			arity[f"{cls}::{m.group(1)}"] = len(split_top(m.group(2)))
	return elements, arity


def judge_slice(label, transcript, verdict, want=None):
	"""The findings on the statuses of one model. `want` maps (kind, element) to a status for the family."""
	findings = []
	entries = verdict.get("slice")
	if entries is None:
		return [f"{label}: status: the verdict file has no slice (outcome {verdict.get('outcome')})"]
	count = collections.Counter((e["kind"], e["element"]) for e in entries)
	for key, n in count.items():
		if n > 1:
			findings.append(f"{label}: status: {key[0]} {key[1]} appears {n} times")
	by = {(e["kind"], e["element"]): e for e in entries}
	listed = {k for k in by if k[0] in KINDS}
	for kind, name in sorted(info_elements(transcript) - listed):
		findings.append(f"{label}: status: {kind} {name} is in `info model` and has no status")
	for kind, name in sorted(listed - info_elements(transcript)):
		findings.append(f"{label}: status: {kind} {name} has a status and is not in `info model`")
	removed = {k[1] for k, e in by.items() if e["status"] == "removed"}
	for (kind, name), e in by.items():
		if e["status"] not in STATUSES:
			findings.append(f"{label}: status: {kind} {name} has status {e['status']}")
		if e["status"] == "removed" and not (e.get("code") or e.get("depends")):
			findings.append(f"{label}: status: removed {kind} {name} names neither a code nor an element it depends on")
		if e["status"] == "removed" and e.get("depends") and e["depends"] not in removed:
			findings.append(f"{label}: status: {name} depends on {e['depends']}, which is not removed")
		if e["status"] == "omitted" and not e.get("reason"):
			findings.append(f"{label}: status: omitted {kind} {name} names no reason")
		owner = name.split("::")[0]
		if kind in ("attribute", "operation", "invariant") and e["status"] != "removed" and owner in removed:
			findings.append(f"{label}: status: {kind} {name} is {e['status']} and its class {owner} is removed")
	for kind, name in sorted(want or {}):
		got = by.get((kind, name), {}).get("status", "absent")
		if got != want[(kind, name)]:
			findings.append(f"{label}: status: {kind} {name} is {got}, expected {want[(kind, name)]}")
	findings += reads_removed(label, transcript, by)
	return findings


def reads_removed(label, transcript, by):
	"""A translated invariant whose OCL text reads a removed attribute of its own class, by `info model`'s text."""
	findings = []
	removed_attrs = collections.defaultdict(set)
	for (kind, name), e in by.items():
		if kind == "attribute" and e["status"] == "removed":
			removed_attrs[name.split("::")[0]].add(name.split("::")[1])
	for m in re.finditer(r"^context\s+(?:\w+\s*:\s*)?(\w+)\s+inv\s+(\w+)\s*:\n((?:[ \t]+.*\n?)+)", transcript, re.MULTILINE):
		cls, inv, text = m.groups()
		entry = by.get(("invariant", f"{cls}::{inv}"))
		if entry and entry["status"] == "translated":
			for attr in sorted(removed_attrs[cls]):
				if re.search(rf"\.{attr}\b", text):
					findings.append(f"{label}: status: invariant {cls}::{inv} is translated and reads the removed attribute {cls}::{attr}")
	return findings


# ---- n-8: TLC's labelled graph replayed in USE on the full model --------------------------------------------------

NODE = re.compile(r'^(-?\d+) \[label="((?:[^"\\]|\\.)*)"(.*)$', re.MULTILINE)
EDGE = re.compile(r'^(-?\d+) -> (-?\d+) \[label="((?:[^"\\]|\\.)*)"', re.MULTILINE)
LABEL = re.compile(r"^(\w+)(?:\((.*)\))?$", re.DOTALL)


def parse_state(label):
	"""(alive, values): the set-valued variables are the classes' alive objects, the function-valued ones the attributes."""
	alive, values = {}, {}
	for var, val in re.findall(r"/\\\\ (\w+) = (.*?)(?=\\n/\\\\ |$)", label):
		if val.startswith("{"):
			alive[var] = set(re.findall(r"\w+", val))
		elif val.startswith("("):
			for obj, v in re.findall(r'(\w+) :> ("[^"]*"|-?\w+)', val):
				values[(var, obj)] = v
		else:
			values[(var, None)] = val
	return alive, values


def use_value(v):
	if v == "TRUE":
		return "true"
	if v == "FALSE":
		return "false"
	if v == "Undef":
		return "undefined"
	if v.startswith('"'):
		return "'" + v[1:-1] + "'"
	return v


def use_argument(v):
	"""A call argument. USE accepts `null` for an undefined Boolean and refuses `undefined`, which is not a value."""
	return "null" if v == "Undef" else use_value(v)


def replay_script(dot, arity):
	"""The script that replays every edge of the graph, and the data to judge it. `arity` gives the parameters of each
	operation, by `Class::op`. Returns (script, edges, nodes, state, classes, unjudged)."""
	nodes = {m.group(1): (m.group(2).replace('\\"', '"'), m.group(3)) for m in NODE.finditer(dot)}
	edges = [(a, b, label.replace('\\"', '"')) for a, b, label in EDGE.findall(dot)]
	inits = [n for n, (_, rest) in nodes.items() if "filled" in rest]
	state = {n: parse_state(label) for n, (label, _) in nodes.items()}
	adjacent = collections.defaultdict(list)
	for a, b, label in edges:
		adjacent[a].append((b, label))
	path, queue = {n: [] for n in inits}, collections.deque(inits)
	while queue:
		u = queue.popleft()
		for b, label in adjacent[u]:
			if b not in path:
				path[b] = path[u] + [(u, b, label)]
				queue.append(b)
	classes = sorted({c for s in state.values() for c in s[0]}, key=len, reverse=True)
	script, unjudged = [], []
	# An `init` operation builds the initial objects, and the shell has no call that builds them with TLC's names.
	# The replay then leaves the whole graph out, and the run counts its edges as not replayed.
	if any(any(objs for objs in state[n][0].values()) for n in inits):
		return [], edges, nodes, state, classes, [], len(edges)

	def command(a, b, label):
		"""The USE call of one edge. A step with parameters is called on the object and with the values that its label
		carries, in the operator's formal order: self first, then the parameters in declaration order."""
		m = LABEL.match(label)
		if m is None:
			return None, f"action {label} is not an action name with arguments"
		name, argtext = m.groups()
		args = split_top(argtext) if argtext is not None else []
		cls = next((c for c in classes if name.startswith(c + "_")), None)
		if cls is None:
			return None, f"action {name} names no class"
		before, after = state[a][0].get(cls, set()), state[b][0].get(cls, set())
		if name == cls + "_new":
			made = sorted(after - before)
			return (f"!create {made[0]} : {cls}", None) if len(made) == 1 else (None, f"action {name} creates {len(made)} objects")
		op = name[len(cls) + 1:]
		params = arity.get(f"{cls}::{op}", 0)
		if params and not args:
			return None, f"action {name} is a step with {params} parameters and its label carries no argument"
		if len(args) != (params + 1 if params else 0):
			return None, f"action {label} carries {len(args)} arguments for an operation with {params} parameters"
		if params:
			if args[0] not in before or before != after:
				return None, f"action {label} names {args[0]}, which is not alive among {sorted(before)}"
			return f"!{args[0]}.{op}({', '.join(use_argument(x) for x in args[1:])})", None
		if len(before) != 1 or before != after:
			return None, f"action {name} with {len(before)} objects alive"
		return f"!{next(iter(before))}.{op}()", None

	for k, (a, b, label) in enumerate(edges):
		steps = path.get(a)
		if steps is None:
			unjudged.append(f"edge {k} {label}: its source is not reachable from an initial state")
			continue
		cmds = []
		for step in steps + [(a, b, label)]:
			c, why = command(*step)
			if c is None:
				unjudged.append(f"edge {k} {label}: {why}")
				break
			cmds.append(c)
		else:
			script += ["reset", f"?'BEGIN {k}'", *cmds]
			_, values = state[b]
			for cls in classes:
				script.append(f"?{cls}.allInstances()")
			for (var, obj), v in sorted(values.items(), key=str):
				if obj is not None and v != "Undef":
					cls = next(c for c in classes if var.startswith(c + "_"))
					script.append(f"?{obj}.{var[len(cls) + 1:]}")
			script.append(f"?'END {k}'")
	return script, edges, nodes, state, classes, unjudged, 0


def replay_findings(label, dot, home, folder, source, arity):
	"""Replays the graph in USE and returns (findings, edges replayed, edges not replayed)."""
	script, edges, _, state, classes, unjudged, skipped = replay_script(dot, arity)
	findings = [f"{label}: replay: {u}" for u in unjudged]
	if not any(s.startswith("?'BEGIN") for s in script):
		return findings, len(edges) - skipped, skipped
	out, _ = use(home, folder, source, "\n".join(script) + "\n")
	for k, (a, b, action) in enumerate(edges):
		m = re.search(rf"-> 'BEGIN {k}' : String\n(.*?)(?:-> 'END {k}' : String)", out, re.DOTALL)
		if not m:
			if not any(f"edge {k} " in u for u in unjudged):
				findings.append(f"{label}: replay: edge {k} {action}: USE stopped before the edge ended")
			continue
		block = m.group(1)
		bad = [ln for ln in block.splitlines() if re.search(r"(?i)error|precondition|does not hold|violat|exception|invalid|undefined variable|mismatched input|no viable alternative", ln)]
		if bad:
			findings.append(f"{label}: replay: edge {k} {action}: USE refuses the call: {bad[0].strip()[:160]}")
			continue
		alive, values = state[b]
		got = re.findall(r"^-> (.*) : (.*)$", block, re.MULTILINE)
		want = [("alive", cls) for cls in classes] + [(var, obj) for (var, obj), v in sorted(values.items(), key=str) if obj is not None and v != "Undef"]
		if len(got) != len(want):
			findings.append(f"{label}: replay: edge {k} {action}: USE answered {len(got)} queries of {len(want)}")
			continue
		for (kind, name), (val, _) in zip(want, got):
			if kind == "alive":
				now = set(re.findall(r"\w+", val[val.find("{"):]))
				if now != alive.get(name, set()):
					findings.append(f"{label}: replay: edge {k} {action}: objects of {name}: USE {sorted(now)}, TLC {sorted(alive.get(name, set()))}")
			elif val != use_value(values[(kind, name)]):
				findings.append(f"{label}: replay: edge {k} {action}: {name}.{kind}: USE {val}, TLC {use_value(values[(kind, name)])}")
	return findings, len(edges), 0


# ---- The cases -------------------------------------------------------------------------------------------------


def run_model(home, folder, source, tlc_jar, label, want=None, undef_step=None):
	"""One model: `info model`, `tla out`, TLC's graph and the replay. Returns (findings, edges, verdict outcome)."""
	transcript, _ = use(home, folder, source, "info model\ntla out\n")
	try:
		verdict = json.loads((Path(folder) / "out" / "tla-verdict.json").read_text(encoding="utf-8"))
	except (OSError, ValueError):
		return [f"{label}: verdict: no readable tla-verdict.json"], 0, "none", 0
	if "slice" not in verdict:
		return ([f"{label}: status: refused with no status for any element, expected a slice"] if want else []), 0, "whole:" + ",".join(sorted({r["code"] for r in verdict.get("refusals", [])})), 0
	findings = judge_slice(label, transcript, verdict, want)
	if verdict["outcome"] == "refused":
		refused = ",".join(sorted({r["code"] for r in verdict.get("refusals", [])}))
		return findings + ([f"{label}: status: refused ({refused}), expected a slice that runs"] if want else []), 0, "whole:" + refused, 0
	dot, note = tlc_graph(folder, tlc_jar)
	if dot is None:
		findings.append(f"{label}: replay: {note}")
		return findings, 0, verdict["outcome"], 0
	if undef_step and not re.search(rf'{undef_step}\(\w+,(?:[^",)]*,)*Undef[,)]', dot):
		findings.append(f"{label}: replay: no edge of {undef_step} carries an Undef argument, and USE accepts null for a Boolean")
	more, edges, skipped = replay_findings(label, dot, home, folder, source, info_model(transcript)[1])
	return findings + more, edges, verdict["outcome"], skipped


def family_case(args):
	home, work, tlc_jar, name, ops, invs = args
	folder = Path(work) / ("family-" + re.sub(r"\W+", "-", name))
	folder.mkdir(parents=True)
	source = folder / "Slice.use"
	source.write_text(family_text(ops, invs), encoding="utf-8")
	undef_step = "Counter_pick" if any(o.name == "pick" for o in ops) else None
	return run_model(home, folder, source, tlc_jar, name, family_expected(ops, invs), undef_step)


def collision_case(args):
	home, work, tlc_jar, name, text, want = args
	folder = Path(work) / name
	folder.mkdir(parents=True)
	source = folder / "Collide.use"
	source.write_text(text, encoding="utf-8")
	return run_model(home, folder, source, tlc_jar, name, want)


def corpus_models(home):
	"""The `.use` files with an operations section among the examples of the USE home, then the plugin's own model."""
	found = []
	for root, _, files in os.walk(Path(home) / "examples", followlinks=True):
		for f in files:
			path = Path(root) / f
			if f.endswith(".use") and re.search(r"^\s*operations\b", strip_comments(path.read_text(encoding="utf-8", errors="ignore")), re.MULTILINE):
				found.append(str(path))
	return sorted(found) + [str(REPO / SELF_MODEL)]


def strip_comments(text):
	text = re.sub(r"/\*.*?\*/", "", text, flags=re.DOTALL)
	return re.sub(r"(--|//).*", "", text)


def corpus_case(args):
	home, work, tlc_jar, model, corpus = args
	folder = Path(work) / ("corpus-" + re.sub(r"\W+", "_", model[-80:]))
	folder.mkdir(parents=True)
	source = folder / Path(model).name
	text = Path(model).read_text(encoding="utf-8", errors="ignore")
	source.write_text(text, encoding="utf-8")
	if "@tla(" not in text:
		text, _ = corpus.annotated(text, corpus.command_operations(corpus.make_use(home, folder), source))
		source.write_text(text, encoding="utf-8")
	return run_model(home, folder, source, tlc_jar, Path(model).name)


def main(argv):
	if len(argv) < 4:
		print(__doc__.strip().splitlines()[2])
		return 2
	use_home, jar, tlc_jar = (Path(a).resolve() for a in argv[1:4])
	keep = Path(argv[argv.index("--keep") + 1]).resolve() if "--keep" in argv else None
	sys.path.insert(0, str(METRICS))
	import corpus
	work = Path(tempfile.mkdtemp())
	try:
		home = work / "home"
		if subprocess.run(["bash", str(USE_HOME_SH), str(use_home), str(jar), str(home)], check=False).returncode != 0:
			print("USE home could not be built")
			return 2
		cases = [] if "--corpus-only" in argv else [(home, work / "family", tlc_jar, *c) for c in family_cases()]
		models = [] if "--family-only" in argv else corpus_models(use_home)
		(work / "family").mkdir()
		findings, edges = [], 0
		with cf.ThreadPoolExecutor(JOBS) as pool:
			family = list(pool.map(family_case, cases))
			if "--corpus-only" not in argv:
				family += list(pool.map(collision_case, [(home, work / "family", tlc_jar, *c) for c in COLLISIONS]))
			(work / "corpus").mkdir()
			rows = list(pool.map(corpus_case, [(home, work / "corpus", tlc_jar, m, corpus) for m in models]))
		skipped = 0
		for f, e, _, k in family + rows:
			findings += f
			edges += e
			skipped += k
		whole = sum(1 for _, _, o, _ in rows if o.startswith("whole:"))
		if keep:
			subprocess.run(["cp", "-r", str(work), str(keep)], check=False)
		summary = f"{len(family)} family cases, {len(rows)} corpus models ({len(rows) - whole} reach TLC, {whole} refused before TLC), {edges} edges replayed in USE" + (f", {skipped} edges not replayed" if skipped else "")
		if findings:
			print(f"FAIL {len(findings)} findings in {summary}")
			for f in findings[:FINDINGS_SHOWN]:
				print(" ", f)
			return 1
		print(f"PASS {summary}")
		return 0
	finally:
		subprocess.run(["rm", "-rf", str(work)], check=False)


if __name__ == "__main__":
	sys.exit(main(sys.argv))
