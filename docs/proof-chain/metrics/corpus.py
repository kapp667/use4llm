"""Run `tla -check` on the shipped USE examples that have operations and record what a CI job would read.

Usage: python3 -I corpus.py REPO USE_HOME WORK TLA2TOOLS_JAR > corpus.tsv

REPO is the repository root. USE_HOME is the folder that `bazel build //use-assembly:use_home` writes,
`bazel-bin/use-assembly/use_home`. WORK is an empty scratch folder, kept for the raw transcripts.
TLA2TOOLS_JAR is the pinned TLC jar.

The models are those of live_acceptance.py, and the self-model of the plugin. Each model gets
`@tla(objects="1")` before each class, as live_acceptance.py does, and `@tla(step="call")` before each
operation that USE's own `info model` lists with no return value and whose body starts with `begin`.
A model that already carries `@tla` settings is run as it is. Each model runs twice, as
`use -nogui -nr [-q] <model> cmds.cmd`, where cmds.cmd holds `tla -check -tlc <jar> out`. The run without
`-q` gives the transcript, and the run with `-q` gives the exit status that a CI job sees.

One row per model, with these columns, and no summary line. The status counts go to stderr:

model        the file name
steps        the number of operations annotated as steps
status       `refused` when the transcript has an `Error: tla: <CODE>` line, `pass` when the exit status under -q
             is 0, `timeout` when a run took longer than TIMEOUT_S, otherwise `other`
exit_q       the exit status under -q
codes        the refusal codes, sorted and comma separated
scope        `yes` when the transcript has the scope line `tla: scope ...`, otherwise `no`
verdict, verdict_exit
             `outcome` and `exit_status` of `out/tla-verdict.json`, or `-` when the run left no readable file
readable     `yes` when the verdict file parses and its `exit_status` equals `exit_q`, otherwise `no`
reached_tlc  `yes` when the transcript has the scope line, which the plugin prints after TLC ran, otherwise `no`
removed, omitted
             the number of elements of the verdict file's `slice` list with that status, or `-` when the verdict
             file has no `slice` list (a refusal of the whole model)
actions, never_enabled, invariants, properties, distinct, initial
             the fields of the scope line, or `-` when the transcript has none
disagreements
             the number of findings of `verify-tla-plugin-slice`'s `judge_slice` on the row: an element of
             `info model` with no status, a status with no element, a removed element with no code and no
             dependency, an element kept in a removed class, a translated invariant that reads a removed attribute.
             `-` when the verdict file has no `slice` list
"""
import collections
import concurrent.futures as cf
import json
import os
import re
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import live_acceptance as la

TIMEOUT_S = 600
JOBS = 4
SELF_MODEL = "plugins/TlaPlugin/model/tla-plugin.use"
COLUMNS = ["model", "steps", "status", "exit_q", "verdict", "verdict_exit", "readable", "codes", "scope", "reached_tlc", "removed", "omitted", "actions", "never_enabled", "invariants", "properties", "distinct", "initial", "disagreements"]
SCOPE_LINE = re.compile(r"^tla: scope (.*)$", re.MULTILINE)
SCOPE_FIELD = re.compile(r"(\w+)=(\S+)")
SCOPE_KEYS = {"actions": "actions", "never_enabled": "never_enabled", "invariants": "invariants", "properties": "properties", "distinct_states": "distinct", "initial_states": "initial"}
OPHEAD = re.compile(r"^(\s*)(\w+)(\s*\([^)]*\)\s*(:\s*[\w(),\s]+?)?)\s*(\n\s*)?(begin)\b", re.MULTILINE)
SLICE_CHECK = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "..", ".claude", "skills", "verify-tla-plugin-slice")
SIGNATURE = re.compile(r"^\s+(\w+)\(")
OPERATION_INDENT = re.compile(r"^  \S")


def command_operations(use, source):
	"""The names of the operations that USE's `info model` lists with no return type.

	A signature sits at two spaces of indentation. An operation body ends with an indented `end`, and only an `end` at the
	margin closes the class.
	"""
	names = set()
	in_operations = False
	for line in use(source, "info model\n")[0].splitlines():
		if line.strip() == "operations":
			in_operations = True
		elif line.rstrip() == "end":
			in_operations = False
		elif in_operations and OPERATION_INDENT.match(line) and (m := SIGNATURE.match(line)) and not has_return_type(line.strip()):
			names.add(m.group(1))
	return names


def has_return_type(signature):
	depth = 0
	for i, c in enumerate(signature):
		depth += c == "("
		depth -= c == ")"
		if c == ")" and depth == 0:
			return signature[i + 1:].strip().startswith(":")
	return False


def make_use(home, folder):
	def use(source, commands, *flags):
		with open(os.path.join(folder, "cmds.cmd"), "w", encoding="utf-8") as h:
			h.write(commands)
		cmd = [
			"java", f"-Djava.util.prefs.userRoot={folder}", f"-Djava.io.tmpdir={folder}",
			"-jar", os.path.join(home, "lib", "use-gui.jar"), f"-H={home}",
			"-nogui", "-nr", *flags, source, "cmds.cmd",
		]
		p = subprocess.run(cmd, cwd=folder, stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=TIMEOUT_S, check=False)
		return p.stdout + p.stderr, p.returncode
	return use


def annotated(text, commands):
	"""The model text with the plugin's settings, and the number of operations made into steps."""
	steps = 0

	def annotate(g):
		nonlocal steps
		if g.group(2) not in commands or g.group(4):
			return g.group(0)
		steps += 1
		return f'{g.group(1)}@tla(step="call")\n{g.group(0)}'
	text = la.CLASS.sub(lambda g: f'{g.group(1)}@tla(objects="1")\n{g.group(1)}{g.group(2)}', text)
	return OPHEAD.sub(annotate, text), steps


def row(repo, home, work, jar, model):
	with open(os.path.join(repo, model), encoding="utf-8", errors="ignore") as h:
		text = h.read()
	folder = os.path.join(work, model.replace("/", "__"))
	os.makedirs(folder, exist_ok=True)
	source = os.path.join(folder, os.path.basename(model))
	use = make_use(home, folder)
	steps = text.count("step=")
	if "@tla(" not in text:
		with open(source, "w", encoding="utf-8") as h:
			h.write(text)
		text, steps = annotated(text, command_operations(use, source))
	with open(source, "w", encoding="utf-8") as h:
		h.write(text)
	result = dict.fromkeys(COLUMNS, "-") | {"model": os.path.basename(model), "steps": steps}
	check = f"info model\ntla -check -tlc {jar} out\n"
	try:
		out, _ = use(source, check)
		_, exit_q = use(source, check, "-q")
	except subprocess.TimeoutExpired:
		return result | {"status": "timeout"}
	with open(os.path.join(folder, "transcript.txt"), "w", encoding="utf-8") as h:
		h.write(out)
	codes = sorted(set(la.REFUSAL.findall(out)))
	result |= {"status": "refused" if codes else ("pass" if exit_q == 0 else "other"), "exit_q": exit_q, "codes": ",".join(codes), "scope": "no"}
	if found := verdict_file(folder):
		result |= {"verdict": found[0], "verdict_exit": found[1]}
	result["readable"] = "yes" if found and found[1] == exit_q else "no"
	result["reached_tlc"] = "no"
	result |= slice_columns(folder, out)
	if line := SCOPE_LINE.search(out):
		result["scope"] = result["reached_tlc"] = "yes"
		result |= {SCOPE_KEYS[k]: v for k, v in SCOPE_FIELD.findall(line.group(1)) if k in SCOPE_KEYS}
	return result


def slice_columns(folder, transcript):
	"""`removed`, `omitted` and `disagreements` of a run whose verdict file has a `slice` list, else an empty dict."""
	try:
		with open(os.path.join(folder, "out", "tla-verdict.json"), encoding="utf-8") as h:
			verdict = json.load(h)
	except (OSError, ValueError):
		return {}
	entries = verdict.get("slice")
	if entries is None:
		return {}
	sys.path.insert(0, SLICE_CHECK)
	import slice_check
	count = collections.Counter(e["status"] for e in entries)
	return {"removed": count["removed"], "omitted": count["omitted"],
		"disagreements": len(slice_check.judge_slice("", transcript, verdict))}


def verdict_file(folder):
	"""`outcome` and `exit_status` of the run's `tla-verdict.json`, or None when it is missing or unreadable."""
	try:
		with open(os.path.join(folder, "out", "tla-verdict.json"), encoding="utf-8") as h:
			data = json.load(h)
		return str(data["outcome"]), int(data["exit_status"])
	except (OSError, ValueError, KeyError, TypeError):
		return None


def main():
	repo, home, work, jar = (os.path.abspath(a) for a in sys.argv[1:5])
	models = [*la.models(repo), SELF_MODEL]
	with cf.ThreadPoolExecutor(JOBS) as pool:
		rows = list(pool.map(lambda m: row(repo, home, work, jar, m), models))
	print("\t".join(COLUMNS))
	for r in rows:
		print("\t".join(str(r[c]) for c in COLUMNS))
	print(f"{len(rows)} models {dict(collections.Counter(r['status'] for r in rows))}", file=sys.stderr)


if __name__ == "__main__":
	main()
