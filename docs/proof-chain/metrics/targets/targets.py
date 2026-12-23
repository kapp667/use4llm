#!/usr/bin/env python3
"""Judge the TLA+ plugin's verdicts on six target models against their TLA+ references.

Usage: python3 -I targets.py [--write] [--runs DIR] [--targets T]

Without --runs, USE and the plugin run on both versions of each model, four at a time, in a temporary folder.
With --runs DIR, the runs in DIR are judged and no process starts. Exit 0 when no run contradicts its reference
and the table equals targets.tsv, 1 on a contradiction or a difference, 2 when the bench cannot run. --write
writes targets.tsv instead, and is refused when a run contradicts its reference.
"""
import argparse
import collections
import concurrent.futures as cf
import dataclasses
import itertools
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import tomllib

VERSIONS = ("reference", "faulty")
COLUMNS = ("model version outcome exit codes distinct reference_distinct operations reference_operations "
	"properties reference_properties postconditions all_postconditions violated reference_violated full_verdict").split()
EXIT_STATUS = {"pass": 0, "partial_pass": 3, "refused": 4, "timeout": 5, "deadlock": 11, "invariant_violated": 12,
	"property_violated": 13, "internal_error": 2, "assumption_false": 10, "evaluation_error": 14}
EXPLORED = ("pass", "partial_pass")
VIOLATING = ("invariant_violated", "property_violated")
FAULTY_OUTCOMES = (*VIOLATING, "deadlock")
TIMEOUT_S = 240
JOBS = 4
NEW = re.compile(r"!new (\w+)\('(\w+)'\)$")
INSERT = re.compile(r"!insert \((\w+), *(\w+)\) into (\w+)$")
SET = re.compile(r"!(\w+)\.(\w+) := (.*)$")
MODEL = re.compile(r"^model ", re.M)
CLASS = re.compile(r"^((?:abstract )?class|associationclass) (\w+)", re.M)
FIRST_CLASS = re.compile(r'^(?:@tla\(objects="\d+"\)\n)?(?:abstract class|class|associationclass) ', re.M)


@dataclasses.dataclass(frozen=True)
class Expect:
	"""The expected.tsv rows of one version of one model."""
	distinct: int
	actions: dict[str, int]
	verdicts: dict[str, str]


@dataclasses.dataclass(frozen=True)
class Target:
	"""One model of targets.toml, with its start.cmd lines and its expected rows per version."""
	name: str
	toml_pools: dict[str, int]
	operations: dict[str, tuple[str, ...]]
	expect: dict[str, Expect]
	start: list[str]


@dataclasses.dataclass(frozen=True)
class Facts:
	"""What one run left in its folder. A timeout has neither an exit code nor a verdict."""
	model: str
	version: str
	exit_code: int | None
	verdict: dict | None


@dataclasses.dataclass
class Judgement:
	"""One row of the table, with the contradictions of its run."""
	model: str
	version: str
	reference_distinct: int
	reference_operations: int
	reference_properties: int
	reference_violated: list[str]
	outcome: str | None = None
	exit_code: int | None = None
	codes: list[str] = dataclasses.field(default_factory=list)
	distinct: int | None = None
	operations: int | None = None
	properties: int | None = None
	postconditions: int | None = None
	all_postconditions: int | None = None
	violated: list[str] = dataclasses.field(default_factory=list)
	full: bool = False
	contradictions: list[str] = dataclasses.field(default_factory=list)


def fail(message):
	print(f"targets.py: {message}", file=sys.stderr)
	sys.exit(2)


def cell(value):
	if isinstance(value, bool):
		return "yes" if value else "no"
	if value is None or value in ([], ""):
		return "-"
	return ",".join(value) if isinstance(value, list) else str(value)


def write(path, text):
	with open(path, "w", encoding="utf-8") as h:
		h.write(text)


def read_start(path):
	"""The lines of a start.cmd, with each `open <file>` line replaced by the lines of that file."""
	if not os.path.isfile(path):
		fail(f"missing input {path}")
	lines = []
	with open(path, encoding="utf-8") as h:
		for raw in h:
			line = raw.strip()
			if line.startswith("open "):
				lines += read_start(os.path.join(os.path.dirname(path), line[5:].strip()))
			elif line:
				lines.append(line)
	return lines


def load_expect(path, version):
	"""One version of expected.tsv. Rows of other versions and of kind `published` are not read."""
	if not os.path.isfile(path):
		fail(f"missing input {path}")
	distinct, actions, verdicts = None, {}, {}
	with open(path, encoding="utf-8") as h:
		next(h)
		for line in (x for x in h if x.strip()):
			row_version, kind, name, value = line.rstrip("\n").split("\t")
			if row_version != version:
				continue
			if kind == "states" and name == "distinct":
				distinct = int(value)
			elif kind == "action":
				actions[name] = int(value)
			elif kind == "verdict":
				verdicts[name] = value
	if distinct is None:
		fail(f"{path} has no states distinct row for {version}")
	return Expect(distinct, actions, verdicts)


def load_inputs(root):
	"""The models of targets.toml in file order, each with its start.cmd and its expected rows."""
	path = os.path.join(root, "targets.toml")
	if not os.path.isfile(path):
		fail(f"missing input {path}")
	with open(path, "rb") as h:
		spec = tomllib.load(h)
	targets = []
	for name, table in spec.items():
		operations = {op: tuple(elements) for op, elements in table["operations"].items()}
		expect = {v: load_expect(os.path.join(root, "references", name, "expected.tsv"), v) for v in VERSIONS}
		reference = set(expect["reference"].actions)
		if reference - set(operations):
			fail(f"{name}: a reference action has no line in targets.toml: {sorted(reference - set(operations))}")
		if set(operations) - reference:
			fail(f"{name}: a targets.toml line has no reference action: {sorted(set(operations) - reference)}")
		start = read_start(os.path.join(root, "models", name, "start.cmd"))
		targets.append(Target(name, dict(table.get("pools", {})), operations, expect, start))
	return targets


def derive_model(target, text):
	"""The run's model: the user's model with the settings a user must add, and the constants of the command file."""
	constants, declared, body, counted = [], [], [], collections.Counter()
	for line in target.start:
		if line.startswith("constants "):
			constants.append(line)
		elif m := NEW.match(line):
			cls, name = m.groups()
			counted[cls] += 1
			declared.append(f"v_{name} : {cls}")
			body.append(f"v_{name} := new {cls}")
		elif m := INSERT.match(line):
			body.append(f"insert (v_{m[1]}, v_{m[2]}) into {m[3]}")
		elif m := SET.match(line):
			body.append(f"v_{m[1]}.{m[2]} := {m[3]}")
		else:
			fail(f"{target.name}: start.cmd line not understood: {line}")
	pools = {**counted, **target.toml_pools}
	text, found = MODEL.subn(lambda _: '@tla(init="World::setup", invariants="every-state")\nmodel ', text, count=1)
	if found != 1:
		fail(f"{target.name}: the model has no model line")
	annotated = set()

	def annotate(m):
		if m[2] not in pools:
			return m[0]
		annotated.add(m[2])
		return f'@tla(objects="{pools[m[2]]}")\n{m[0]}'
	text = CLASS.sub(annotate, text)
	if set(pools) - annotated:
		fail(f"{target.name}: no class {sorted(set(pools) - annotated)} for the pools")
	statements = ([f"declare {', '.join(declared)}"] if declared else []) + body
	world = ('@tla(objects="1")\nclass World\noperations\n  setup()\n  begin\n    '
		+ ";\n    ".join(statements) + "\n  end\nend\n\n")
	first = FIRST_CLASS.search(text)
	if first is None:
		fail(f"{target.name}: the model has no class")
	return text[:first.start()] + world + text[first.start():], constants


def run_all(targets, root, work):
	"""Stage both versions of every target in work, then run USE on four at a time. A timeout writes no exit file."""
	use_home, tla_tools = os.environ.get("USE_HOME"), os.environ.get("TLA_TOOLS")
	if not use_home or not tla_tools:
		fail("USE_HOME and TLA_TOOLS must be set")
	if not os.path.isfile(os.path.join(use_home, "lib", "use-gui.jar")):
		fail(f"missing input {os.path.join(use_home, 'lib', 'use-gui.jar')}")
	if not os.path.isfile(tla_tools):
		fail(f"missing input {tla_tools}")
	if shutil.which("java") is None:
		fail("java is not on the PATH")
	jobs = []
	for t in targets:
		for version in VERSIONS:
			source = os.path.join(root, "models", t.name, "faulty.use" if version == "faulty" else f"{t.name}.use")
			if not os.path.isfile(source):
				fail(f"missing input {source}")
			with open(source, encoding="utf-8") as h:
				model, constants = derive_model(t, h.read())
			folder = os.path.join(work, f"{t.name}-{version}")
			os.makedirs(folder)
			write(os.path.join(folder, f"{t.name}.use"), model)
			write(os.path.join(folder, "cmds.cmd"), "\n".join([*constants, f"tla -check -tlc {tla_tools} out"]) + "\n")
			jobs.append((folder, f"{t.name}.use"))

	def run(job):
		folder, model_file = job
		cmd = ["java", f"-Djava.util.prefs.userRoot={folder}", f"-Djava.io.tmpdir={folder}",
			"-jar", os.path.join(use_home, "lib", "use-gui.jar"), f"-H={use_home}",
			"-nogui", "-nr", "-q", model_file, "cmds.cmd"]
		try:
			done = subprocess.run(cmd, cwd=folder, stdin=subprocess.DEVNULL, capture_output=True, text=True,
				errors="replace", timeout=TIMEOUT_S, check=False)
		except subprocess.TimeoutExpired:
			return
		write(os.path.join(folder, "use.log"), done.stdout + done.stderr)
		write(os.path.join(folder, "exit"), f"{done.returncode}\n")
	with cf.ThreadPoolExecutor(JOBS) as pool:
		list(pool.map(run, jobs))


def read_run(folder, target, version):
	"""The facts of one run. The slice of a reference run, when present, must list every element of its operations."""
	if not os.path.isdir(folder):
		fail(f"missing input {folder}")
	exit_code = None
	exit_path = os.path.join(folder, "exit")
	if os.path.exists(exit_path):
		with open(exit_path, encoding="utf-8") as h:
			text = h.read().strip()
		if not re.fullmatch(r"-?\d+", text):
			fail(f"{exit_path} does not hold an exit status")
		exit_code = int(text)
	verdict = None
	path = os.path.join(folder, "out", "tla-verdict.json")
	if os.path.isfile(path):
		with open(path, encoding="utf-8") as h:
			try:
				verdict = json.load(h)
			except json.JSONDecodeError:
				verdict = None
		if not isinstance(verdict, dict):
			verdict = None
	if verdict is not None and version == "reference" and "slice" in verdict:
		listed = {e["element"] for e in verdict["slice"]}
		for op, elements in target.operations.items():
			for e in elements:
				if e not in listed:
					fail(f"{folder}: the slice does not list {e}, an element of {op}")
	return Facts(target.name, version, exit_code, verdict)


def judge(facts, target):
	"""The judgement of one run against its reference. Pure: it reads the facts and the target only."""
	exp = target.expect[facts.version]
	ref = target.expect["reference"]
	j = Judgement(facts.model, facts.version, exp.distinct, len(exp.actions), len(exp.verdicts),
		sorted(p for p, v in exp.verdicts.items() if v == "violated"))
	j.exit_code = facts.exit_code
	if facts.verdict is None:
		if facts.exit_code is None:
			j.outcome = "timeout"
		else:
			j.contradictions.append("no readable verdict file")
		return j
	v = facts.verdict
	outcome, status = v.get("outcome"), v.get("exit_status")
	distinct, initial = v.get("distinct_states"), v.get("initial_states")
	refusals, violated = v.get("refusals", []), v.get("violated", [])
	entries = v.get("slice", [])
	never = set(v.get("never_enabled", []))
	status_of = {e["element"]: e["status"] for e in entries}
	explored = outcome in EXPLORED and distinct is not None and initial is not None and distinct > initial
	complete = explored and distinct == exp.distinct
	c = j.contradictions
	j.outcome, j.distinct = outcome, distinct
	j.codes = sorted({r["code"] for r in refusals})
	j.violated = sorted(violated)

	if facts.exit_code != status:
		c.append(f"the process exits {cell(facts.exit_code)}, exit_status is {cell(status)}")
	if outcome not in EXIT_STATUS or status != EXIT_STATUS[outcome]:
		c.append(f"outcome {outcome} with exit_status {cell(status)}")
	if outcome in EXPLORED and (refusals or violated or "slice" not in v or not explored):
		c.append(f"outcome {outcome} with refusals, violated names or no slice, or without more distinct states than initial states")
	if outcome == "pass" and distinct is not None and distinct != exp.distinct:
		c.append(f"{distinct} distinct states, the reference has {exp.distinct}")
	for name in violated:
		if name not in ref.verdicts:
			c.append(f"violated names {name}, which is no reference property")
	removed = [e["element"] for e in entries if e["status"] == "removed"]
	if outcome == "pass" and removed:
		c.append("pass with removed elements: " + ", ".join(removed))

	def translated(elements):
		return all(status_of.get(e) == "translated" for e in elements)
	reached = {op for op, els in target.operations.items() if explored and translated(els) and not never & set(els)}
	j.operations = len(reached)
	if outcome == "pass":
		for op, els in target.operations.items():
			count = exp.actions.get(op, 0)
			if op in reached and count == 0:
				c.append(f"{op} is reached and the reference counts 0 steps")
			if op not in reached and translated(els) and count > 0:
				c.append(f"{op} is not reached, all its elements are translated, the reference counts {count} steps")

	def verdict_of(name):
		if (outcome in VIOLATING and name in violated) or (name == "NoDeadlock" and outcome == "deadlock"):
			return "violated"
		elements = [e for e in entries
			if e["kind"] in ("invariant", "postcondition") and e["element"].endswith("::" + name)]
		if complete and elements and all(e["status"] == "translated" for e in elements):
			return "holds"
		return None
	counted = 0
	for name in sorted(ref.verdicts):
		computed = verdict_of(name)
		if computed is None:
			continue
		if computed == exp.verdicts.get(name):
			counted += 1
		else:
			c.append(f"property {name} is {computed}, the reference says {exp.verdicts.get(name, '-')}")
	j.properties = counted
	if "slice" in v:
		post = [e for e in entries if e["kind"] == "postcondition"]
		j.all_postconditions = len(post)
		j.postconditions = sum(e["status"] == "translated" for e in post) if complete else 0

	if facts.version == "reference":
		j.full = (outcome == "pass" and complete and j.operations == len(target.operations)
			and counted == len(ref.verdicts) and not c)
	else:
		j.full = outcome in FAULTY_OUTCOMES and counted > 0 and not c
	return j


def judge_runs(folder, targets):
	return [judge(read_run(os.path.join(folder, f"{t.name}-{v}"), t, v), t) for t in targets for v in VERSIONS]


def table_lines(judgements):
	lines = ["\t".join(COLUMNS)]
	for j in judgements:
		values = (j.model, j.version, j.outcome, j.exit_code, j.codes, j.distinct, j.reference_distinct,
			j.operations, j.reference_operations, j.properties, j.reference_properties, j.postconditions,
			j.all_postconditions, j.violated, j.reference_violated, j.full)
		lines.append("\t".join(cell(x) for x in values))
	return lines


def differences(committed, measured):
	lines = []
	for c, m in itertools.zip_longest(committed, measured, fillvalue=""):
		if c != m:
			lines += [f"committed {c}", f"measured {m}"]
	return lines


def summary_lines(judgements, targets):
	by = {(j.model, j.version): j for j in judgements}
	lines = []
	full_models = ops = ops_total = props = props_total = 0
	for t in targets:
		r, f = by[t.name, "reference"], by[t.name, "faulty"]
		full = r.full and f.full
		full_models += full
		ops += r.operations or 0
		ops_total += r.reference_operations
		props += r.properties or 0
		props_total += r.reference_properties
		lines.append(f"{t.name}: full verdict {cell(full)}, {r.operations or 0} of {r.reference_operations} "
			f"called operations, {r.properties or 0} of {r.reference_properties} reference properties, "
			f"{cell(r.outcome)} / {cell(f.outcome)}")
	lines.append(f"{full_models} of {len(targets)} models with a full verdict, {ops} of {ops_total} called "
		f"operations, {props} of {props_total} reference properties")
	return lines


def print_report(contradictions, diffs, judgements, targets):
	for line in [*contradictions, *diffs, *summary_lines(judgements, targets)]:
		print(line)


def main():
	parser = argparse.ArgumentParser(description="Judge the TLA+ plugin's verdicts against the TLA+ references.")
	parser.add_argument("--write", action="store_true", help="write targets.tsv instead of comparing it")
	parser.add_argument("--runs", metavar="DIR", help="judge the runs in DIR and start none")
	parser.add_argument("--targets", default=os.path.dirname(os.path.abspath(__file__)),
		help="the folder with targets.toml, models and references")
	args = parser.parse_args()
	targets = load_inputs(args.targets)
	if args.runs:
		if not os.path.isdir(args.runs):
			fail(f"missing input {args.runs}")
		judgements = judge_runs(args.runs, targets)
	else:
		with tempfile.TemporaryDirectory() as work:
			run_all(targets, args.targets, work)
			judgements = judge_runs(work, targets)
	contradictions = [f"CONTRADICTION {j.model} {j.version}: {m}" for j in judgements for m in j.contradictions]
	measured = table_lines(judgements)
	path = os.path.join(args.targets, "targets.tsv")
	if args.write:
		print_report(contradictions, [], judgements, targets)
		if contradictions:
			print("targets.tsv not written: a run contradicts its reference", file=sys.stderr)
			return 1
		write(path, "\n".join(measured) + "\n")
		return 0
	if not os.path.isfile(path):
		fail(f"missing input {path}, run with --write first")
	with open(path, encoding="utf-8") as h:
		diffs = differences(h.read().splitlines(), measured)
	print_report(contradictions, diffs, judgements, targets)
	return 1 if contradictions or diffs else 0


if __name__ == "__main__":
	sys.exit(main())
