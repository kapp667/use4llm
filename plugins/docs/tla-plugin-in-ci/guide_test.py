"""Tests the guide check-a-model-in-ci.md, so that it cannot go stale.

The test copies example/ into an empty folder, puts the released files where get-tools.sh puts them, and runs the
guide top to bottom in that folder, by this contract:

1. Every fenced `sh` block runs in order with `bash -e -o pipefail`. Its exit status is 0, or N when the last line of
   the block is `# exit status N`. A block after `<!-- not run by the test: <reason> -->` does not run.
2. A `json` block after an `sh` block is that block's exact standard output as parsed JSON. A `text` block after an
   `sh` block holds lines of its standard output, in order. A line that ends in ` ...` stands for an output line that
   starts with the text before the dots. "After" allows blank lines and one sentence that ends with a colon.
3. Every row of a `| Command | Exit status | Outcome |` table runs, with that status and that outcome.
4. The `| Outcome | Exit status |` table lists exactly the outcomes of the plugin's self-model.
5. A `yaml` block is a step of the example's workflow (STEP). The test puts it after the last step that checks a
   model, and runs its command with its `env:` values in the folder where the blocks above it ran. Its exit status
   is 0.

Anything the parser cannot place is a failure. The test also proves that the check catches a stale guide, that
check-model.sh stays red for every run that is no pass, and that the workflow runs only commands that pass.
"""
import json
import os
import re
import shutil
import subprocess
import tempfile
import unittest
import zipfile
from dataclasses import dataclass, field

SRCDIR = os.environ["TEST_SRCDIR"]
GUIDE_NAME = "check-a-model-in-ci.md"
FENCE = re.compile(r"(\s*)(`{3,}|~{3,})\s*(.*?)\s*")
SKIP = re.compile(r"<!-- not run by the test: (?!-->)\S.*? -->")
EXIT = re.compile(r"# exit status (\d+)")
CODE_SPAN = re.compile(r"`([^`]+)`")
MODEL = re.compile(r"([\w.-]+)\.use\b")
# A step of the workflow that runs check-model.sh, in the one shape that the test reads.
STEP = re.compile(
	r"^      - name: .+\n"
	r"        if: \$\{\{ !cancelled\(\) \}\}\n"
	r"(?:        env:\n(?P<env>(?:          \w+: \w[\w =,]*\n)+))?"
	r"        run: (?P<command>\./check-model\.sh(?: [\w./-]+)+)\n"
	r"(?=\n*(?:      [-#]|\Z))", re.MULTILINE)


@dataclass
class Block:
	"""An sh block, with the output blocks that follow it. Lines are numbers in the guide."""
	line: int
	body: list
	skipped: bool
	status: int = 0
	json_line: int = 0  # 0: no json block
	json_value: object = None
	text_line: int = 0  # 0: no text block
	text: list = field(default_factory=list)


@dataclass
class Row:
	line: int
	command: str
	status: int
	outcome: str
	model: str


@dataclass
class Outcome:
	line: int
	name: str
	status: int


@dataclass
class Guide:
	blocks: list = field(default_factory=list)
	rows: list = field(default_factory=list)
	outcomes: list = field(default_factory=list)
	steps: list = field(default_factory=list)  # (line, text) of each yaml block
	outcome_table: int = 0  # the line of its header
	problems: list = field(default_factory=list)


def runfile(variable):
	return os.path.join(SRCDIR, os.environ[variable])


def read(path):
	with open(path, encoding="utf-8") as f:
		return f.read()


def write(path, text):
	with open(path, "w", encoding="utf-8") as f:
		f.write(text)


def at(line, message):
	return f"{GUIDE_NAME}:{line}: {message}"


def cells(row):
	return [c.strip().replace("\\|", "|") for c in re.split(r"(?<!\\)\|", row.strip().strip("|"))]


def code_span(cell):
	m = CODE_SPAN.fullmatch(cell)
	return m.group(1) if m else None


def parse_table(table, line, guide):
	"""One table of the guide, whose header is on `line`. Only the two tables of the contract are read."""
	header = cells(table[0])
	if header[:3] == ["Command", "Exit status", "Outcome"]:
		kind = "command"
	elif header[:2] == ["Outcome", "Exit status"]:
		kind = "outcome"
		if guide.outcome_table:
			guide.problems.append(at(line, "a second outcome table"))
		guide.outcome_table = line
	else:
		if header[0].lower() in ("command", "outcome") or any("exit status" in c.lower() for c in header):
			guide.problems.append(at(line, f"cannot place a table with the header {header}"))
		return
	if len(table) < 2 or not re.fullmatch(r"[\s|:-]+", table[1]):
		guide.problems.append(at(line, "the table has no separator line"))
		return
	for number, row in enumerate(table[2:], line + 2):
		c = cells(row) + ["", "", ""]
		if kind == "command":
			command, status, outcome = code_span(c[0]), c[1], code_span(c[2])
			model = MODEL.search(command or "")
			if command and status.isdigit() and outcome and model:
				guide.rows.append(Row(number, command, int(status), outcome, model.group(1)))
			else:
				guide.problems.append(at(number, f"cannot place the command row {row.strip()!r}"))
		else:
			name, status = code_span(c[0]), c[1]
			if name and status.isdigit():
				guide.outcomes.append(Outcome(number, name, int(status)))
			else:
				guide.problems.append(at(number, f"cannot place the outcome row {row.strip()!r}"))


def sh_block(line, body, skipped, guide):
	block = Block(line, body, skipped)
	for k, text in enumerate(body):
		if re.match(r"\s*#\s*exit\s+status", text):
			status = EXIT.fullmatch(text.strip())
			if status and k == len(body) - 1:
				block.status = int(status.group(1))
			else:
				guide.problems.append(at(line + 1 + k, "`# exit status N` must be the last line of its block"))
	guide.blocks.append(block)
	return block


def parse(text):
	"""The blocks and tables of the guide, and every construct that the contract cannot place."""
	lines = text.split("\n")
	guide = Guide()
	skip = 0       # the line of a skip comment that waits for its block
	before = None  # the sh block whose output block may still come
	lead = []      # the paragraphs since that block
	blank = True
	i = 0
	while i < len(lines):
		line, number, stripped = lines[i], i + 1, lines[i].strip()
		fence = FENCE.fullmatch(line)
		if fence:
			indent, mark, info = fence.groups()
			end = next((j for j in range(i + 1, len(lines))
				if re.fullmatch(rf"\s*{mark[0]}{{{len(mark)},}}\s*", lines[j])), None)
			if end is None:
				guide.problems.append(at(number, "a fenced block that never ends"))
				break
			body = [b.removeprefix(indent) for b in lines[i + 1:end]]
			language = info.split()[0] if info else ""
			if language == "sh":
				before = sh_block(number, body, bool(skip), guide)
			elif language in ("json", "text"):
				introduced = not lead or (len(lead) == 1 and lead[0][-1].endswith(":"))
				if before is None or before.skipped or not introduced or skip:
					guide.problems.append(at(number, f"this {language} block does not follow an sh block that runs"))
				elif language == "json":
					try:
						before.json_value, before.json_line = json.loads("\n".join(body)), number
					except ValueError as e:
						guide.problems.append(at(number, f"invalid JSON: {e}"))
				else:
					before.text, before.text_line = body, number
				before = None
			elif language == "yaml":
				step = "\n".join(body) + "\n"
				if skip or not STEP.fullmatch(step):
					guide.problems.append(at(number, "cannot place this yaml block; it is no step of the workflow"))
				else:
					guide.steps.append((number, step))
				before = None
			else:
				guide.problems.append(at(number, f"cannot place a fenced block of language {language!r}"))
				before = None
			skip, lead, blank = 0, [], True
			i = end + 1
			continue
		if skip and stripped:
			guide.problems.append(at(skip, "a skip comment with no sh block after it"))
			skip = 0
		if "```" in line or "~~~" in line:
			guide.problems.append(at(number, "cannot place a fence inside a line"))
		if stripped.startswith("<!--"):
			if SKIP.fullmatch(stripped):
				skip = number
			else:
				guide.problems.append(at(number, f"cannot place the comment {stripped!r}; a skip comment needs a reason"))
			before = None
		elif stripped.startswith("|"):
			end = i
			while end < len(lines) and lines[end].strip().startswith("|"):
				end += 1
			parse_table(lines[i:end], number, guide)
			before, blank = None, True
			i = end
			continue
		elif not stripped:
			blank = True
		elif re.match(r"#|[-*+>]\s|\d+[.)]\s", stripped):
			before, blank = None, False
		else:
			if blank:
				lead.append([])
			lead[-1].append(stripped)
			blank = False
		i += 1
	if skip:
		guide.problems.append(at(skip, "a skip comment with no sh block after it"))
	if all(b.skipped for b in guide.blocks):
		guide.problems.append(at(1, "no sh block runs"))
	if not guide.rows:
		guide.problems.append(at(1, "no command row"))
	if not guide.outcomes:
		guide.problems.append(at(1, "no outcome row"))
	return guide


def model_outcomes():
	"""The outcomes and exit statuses that the plugin's self-model creates."""
	text = read(runfile("SELF_MODEL"))
	found = re.findall(r"o := new VerdictOutcome; o\.name := '(\w+)'; o\.status := (\d+);", text)
	if not found or len(found) != len(re.findall(r"new VerdictOutcome\b", text)):
		raise AssertionError("cannot read the outcome table of tla-plugin.use")
	return {name: int(status) for name, status in found}


def bash(command, cwd, env={}):
	return subprocess.run(["bash", "-e", "-o", "pipefail", "-c", command], cwd=cwd, stdin=subprocess.DEVNULL,
		capture_output=True, text=True, timeout=200, env=os.environ | env)


def model_steps(workflow):
	"""The steps of a workflow that run check-model.sh. Such a command, an env: or a working-directory: anywhere else
	fails."""
	rest = STEP.sub(lambda m: "\n" * m[0].count("\n"), workflow)
	for number, line in enumerate(rest.split("\n"), 1):
		if re.search(r"check-model\.sh|^\s*(- )?(env|working-directory):", re.sub(r"(^|\s)#.*", "", line)):
			raise AssertionError(f"check-models.yml:{number}: the test cannot place {line.strip()!r}")
	return list(STEP.finditer(workflow))


def run_step(step, cwd):
	env = dict(line.strip().split(": ", 1) for line in (step["env"] or "").splitlines())
	return bash(step["command"], cwd, env)


def tail(done):
	return "\n".join((done.stdout + done.stderr).rstrip().split("\n")[-15:])


class GuideTest(unittest.TestCase):
	@classmethod
	def setUpClass(cls):
		# The build's java, python3 and jq come first on PATH (build/rules/junit.bzl, test_tools).
		for folder in read(runfile("JUNIT_TOOLS")).split():
			os.environ["PATH"] = os.path.join(SRCDIR, folder) + os.pathsep + os.environ["PATH"]
		os.environ.pop("TIME_LIMIT", None)
		os.environ.pop("CONSTANTS", None)
		cls.tmp = tempfile.mkdtemp(dir=os.environ.get("TEST_TMPDIR"))
		cls.guide_text = read(runfile("GUIDE"))
		cls.example = os.path.join(os.path.dirname(runfile("GUIDE")), "example")
		cls.workflow = read(os.path.join(cls.example, ".github", "workflows", "check-models.yml"))
		cls.release = os.path.join(cls.tmp, "release")
		with zipfile.ZipFile(runfile("RELEASE_ZIP")) as z:
			for entry in z.infolist():
				path = z.extract(entry, cls.release)
				if entry.external_attr >> 16:
					os.chmod(path, (entry.external_attr >> 16) & 0o7777)
		shutil.copy(runfile("TLC_JAR"), os.path.join(cls.release, "tla2tools.jar"))
		cls.results = {}  # what each block and row did, so that a changed guide runs only what it changed
		cls.work = cls.folder("guide")
		cls.base = cls.check(cls.guide_text)

	@classmethod
	def folder(cls, name, use_home=True):
		"""A new copy of the example, with tools/ as get-tools.sh leaves it. use_home=False leaves USE out."""
		folder = os.path.join(cls.tmp, name)
		shutil.copytree(cls.example, folder, ignore=shutil.ignore_patterns("tools", "out"))
		os.mkdir(os.path.join(folder, "tools"))
		shutil.copy(os.path.join(cls.release, "tla2tools.jar"), os.path.join(folder, "tools"))
		if use_home:
			os.symlink(os.path.join(cls.release, "use-7.5.0"), os.path.join(folder, "tools", "use-7.5.0"))
		return folder

	@classmethod
	def run_block(cls, index, block):
		command = "\n".join(block.body)
		key = ("sh", index, command)
		if key not in cls.results:
			cls.results[key] = bash(command, cls.work)
		done = cls.results[key]
		shown = " / ".join(b for b in block.body if not b.startswith("#"))
		if done.returncode != block.status:
			return [at(block.line, f"{shown!r}: expected exit status {block.status}, got {done.returncode}\n{tail(done)}")]
		failures = []
		if block.json_line:
			want = json.dumps(block.json_value, sort_keys=True)
			try:
				got = json.dumps(json.loads(done.stdout), sort_keys=True)
			except ValueError:
				got = None
			if got != want:
				failures.append(at(block.json_line, f"{shown!r}: expected the JSON\n{want}\ngot\n{got or tail(done)}"))
		output = iter(line.rstrip() for line in done.stdout.split("\n"))
		for number, expected in enumerate(block.text, block.text_line + 1):
			want = expected.rstrip()
			dots = want.endswith(" ...")
			# any() consumes the iterator, so the lines must be in this order
			if not any(line.startswith(want[:-3]) if dots else line == want for line in output):
				failures.append(at(number, f"{shown!r}: expected the line {expected!r}, got\n{tail(done)}"))
				break
		return failures

	@classmethod
	def run_row(cls, index, row):
		key = ("row", index, row.command)
		if key not in cls.results:
			out = os.path.join(cls.work, "out", row.model)
			shutil.rmtree(out, ignore_errors=True)
			done = bash(row.command, cls.work)
			try:
				outcome = json.loads(read(os.path.join(out, "tla-verdict.json")))["outcome"]
			except (OSError, ValueError, KeyError):
				outcome = "no readable verdict file"
			cls.results[key] = (done, outcome)
		done, outcome = cls.results[key]
		failures = []
		if done.returncode != row.status:
			failures.append(at(row.line,
				f"{row.command!r}: expected exit status {row.status}, got {done.returncode}\n{tail(done)}"))
		if outcome != row.outcome:
			failures.append(at(row.line, f"{row.command!r}: expected outcome {row.outcome}, got {outcome}"))
		return failures

	@classmethod
	def run_guide_step(cls, index, step):
		line, text = step
		key = ("yaml", index, text)
		if key not in cls.results:
			end = model_steps(cls.workflow)[-1].end()
			added = model_steps(cls.workflow[:end] + "\n" + text + cls.workflow[end:])[-1]
			cls.results[key] = run_step(added, cls.work)
		done = cls.results[key]
		if done.returncode != 0:
			return [at(line, f"the step of this block: expected exit status 0, got {done.returncode}\n{tail(done)}")]
		return []

	@classmethod
	def check(cls, text):
		"""Every failure of one text of the guide."""
		guide = parse(text)
		failures = list(guide.problems)
		steps = [(b.line, cls.run_block, i, b) for i, b in enumerate(guide.blocks) if not b.skipped]
		steps += [(r.line, cls.run_row, i, r) for i, r in enumerate(guide.rows)]
		steps += [(s[0], cls.run_guide_step, i, s) for i, s in enumerate(guide.steps)]
		for _, run, index, item in sorted(steps, key=lambda step: step[0]):
			failures += run(index, item)
		model, listed = model_outcomes(), set()
		for row in guide.outcomes:
			if row.name in listed:
				failures.append(at(row.line, f"outcome {row.name} is listed twice"))
			listed.add(row.name)
			if model.get(row.name) != row.status:
				failures.append(at(row.line, f"outcome {row.name}: the guide says exit status {row.status}, "
					f"the plugin's table says {model.get(row.name, 'there is no such outcome')}"))
		for name in sorted(model.keys() - listed):
			failures.append(at(guide.outcome_table, f"the outcome table lacks {name}, exit status {model[name]}"))
		return failures

	def assert_refused_at(self, number, failures, base):
		new = [f for f in failures if f not in base]
		self.assertTrue(new, "the check accepted the changed guide")
		for failure in new:
			self.assertTrue(failure.startswith(at(number, "")), f"line {number} is not named: {failure}")

	def test_the_guide_passes(self):
		self.assertEqual(len(self.base), 0, "\n\n" + "\n\n".join(self.base))

	def test_a_stale_guide_fails_and_names_the_line(self):
		guide = parse(self.guide_text)
		lines = self.guide_text.split("\n")
		row = guide.rows[0]
		block = next(b for b in guide.blocks if not b.skipped and "check-model.sh" in "\n".join(b.body))
		mistyped = block.line + 1 + next(k for k, b in enumerate(block.body) if "check-model.sh" in b)
		shown = next(b for b in guide.blocks if b.json_line).json_line
		value = next(n for n in range(shown + 1, len(lines) + 1) if re.search(r": \d+", lines[n - 1]))
		first, last = guide.outcomes[0], guide.outcomes[-1]
		wrong_outcome = "refused" if row.outcome != "refused" else "pass"
		dots = next(n for b in guide.blocks for n, t in enumerate(b.text, b.text_line + 1) if t.endswith(" ..."))
		step = guide.steps[0][0]
		env = next(n for n in range(step + 1, len(lines) + 1) if lines[n - 1].strip() == "env:") + 1

		def changed(number, old, new):
			copy = list(lines)
			copy[number - 1], count = re.subn(old, new, copy[number - 1], count=1)
			self.assertEqual(count, 1, f"the change of line {number} found nothing to replace")
			return "\n".join(copy)

		def plus_one(match):
			return str(int(match.group()) + 1)

		cases = {
			"a wrong exit status in a row": (row.line, changed(row.line, rf"(?<=\| ){row.status}(?= \|)", plus_one)),
			"a wrong outcome in a row": (row.line, changed(row.line, f"`{row.outcome}`", f"`{wrong_outcome}`")),
			"a mistyped command in a row": (row.line, changed(row.line, "check-model", "check-modle")),
			"a mistyped command in a block": (block.line, changed(mistyped, "check-model", "check-modle")),
			"a wrong value in a json block": (shown, changed(value, r"(?<=: )\d+", plus_one)),
			"a wrong status in the outcome table": (first.line,
				changed(first.line, rf"(?<=\| ){first.status}(?= \|)", plus_one)),
			"a row removed from the outcome table": (guide.outcome_table,
				"\n".join(lines[:last.line - 1] + lines[last.line:])),
			"a wrong prefix before the dots": (dots, changed(dots, r".(?= \.\.\.$)", "#")),
			"a wrong env value in the yaml block": (step, changed(env, r"\w+(?= =)", "seats")),
		}
		for name, (number, text) in cases.items():
			with self.subTest(name):
				self.assert_refused_at(number, self.check(text), self.base)

	def test_the_parser_refuses_what_it_cannot_place(self):
		base = parse(self.guide_text).problems
		end = len(self.guide_text.split("\n")) + 1  # the line of the first appended line
		# name: (the lines appended to the guide, the appended line that the refusal names)
		cases = {
			"an unknown language": ("```bash\nfalse\n```", 0),
			"a block with no language": ("```\nfalse\n```", 0),
			"an unterminated block": ("```sh\nfalse", 0),
			"a fence in a list item": ("- ```sh", 0),
			"a skip comment with no reason": ("<!-- not run by the test: -->\n```sh\nfalse\n```", 0),
			"a skip comment with no block": ("<!-- not run by the test: network -->\n\nText.", 0),
			"an exit status before the end": ("```sh\n# exit status 1\nfalse\n```", 1),
			"a text block after a paragraph": ("```sh\ntrue\n```\n\nIt prints.\n\n```text\nx\n```", 6),
			"a renamed command table": ("| Command | Status | Outcome |\n| --- | --- | --- |", 0),
			"a yaml block that is no step": ("```yaml\non: push\n```", 0),
			"a yaml step with another key": ("```yaml\n      - name: x\n        if: ${{ !cancelled() }}\n"
				"        run: ./check-model.sh models/booking.use\n        continue-on-error: true\n```", 0),
		}
		for name, (appended, offset) in cases.items():
			with self.subTest(name):
				self.assert_refused_at(end + offset, parse(self.guide_text + "\n" + appended).problems, base)
		with self.subTest("no block and no row"):
			self.assertEqual(len(parse("# A guide\n").problems), 3)

	def test_check_model_is_red_for_a_run_that_is_no_pass(self):
		folder = self.folder("red")
		models = os.path.join(folder, "models")

		def derive(name, source, old, new=""):
			content, count = re.subn(old, new, read(os.path.join(models, source)), flags=re.MULTILINE)
			self.assertTrue(count, f"{name}: the change of {source} found nothing to replace")
			write(os.path.join(models, name), content)

		shutil.copy(os.path.join(models, "booking.use"), os.path.join(models, "booking.txt"))
		shutil.copy(os.path.join(models, "booking-price.expect"), os.path.join(models, "price.txt"))
		derive("translated.expect", "booking-price.expect", r"\Z", "Show::NotOversold\n")
		derive("no-element.expect", "booking-price.expect", r"\Z", "Show::NoSuchElement\n")
		derive("no-invariant.use", "booking-price.use", r"^context Show inv Not.*\n")
		derive("broken.use", "booking.use", r"sold \+ 1$", "sold +")
		broken = next(n for n, line in enumerate(read(os.path.join(models, "broken.use")).split("\n"), 1)
			if line.endswith("sold +"))
		price = "./check-model.sh models/booking-price.use"
		stale = "the expect file names elements that were not left out: "
		# name: (the command, what its output says)
		cases = {
			"no argument": ("./check-model.sh", "usage: "),
			"three arguments": (f"{price} models/booking-price.expect models/booking-faulty.use", "usage: "),
			"a model that is no .use file": ("./check-model.sh models/booking.txt", "usage: "),
			"two .use files": ("./check-model.sh models/booking.use models/booking-faulty.use", "usage: "),
			"a second argument that is no .expect file": (f"{price} models/price.txt", "usage: "),
			"a missing file": ("./check-model.sh models/nothing.use", "there is no file models/nothing.use"),
			"an expect line for a translated element": (f"{price} models/translated.expect", stale + "Show::NotOversold"),
			"an expect line for no element": (f"{price} models/no-element.expect", stale + "Show::NoSuchElement"),
			"the only invariant accepted away": (
				"./check-model.sh models/no-invariant.use models/booking-price.expect",
				"TLC checked no invariant, no property and no deadlock"),
			"a parse error": ("./check-model.sh models/broken.use", f"broken.use:line {broken}:"),
			"CONSTANTS without constants": ("CONSTANTS='capacity = 3' ./check-model.sh models/booking.use",
				"The model declares no constants."),
		}
		for name, (command, says) in cases.items():
			with self.subTest(name):
				done = bash(command, folder)
				self.assertNotEqual(done.returncode, 0, tail(done))
				self.assertIn(says, done.stdout + done.stderr, tail(done))

	def test_check_model_is_green_only_for_a_pass(self):
		real = self.folder("real")
		done = bash("./check-model.sh models/booking.use", real)
		self.assertEqual(done.returncode, 0, tail(done))
		text = read(os.path.join(real, "out", "booking", "tla-verdict.json"))
		cfg = read(os.path.join(real, "out", "booking", "Booking.cfg"))
		verdict = json.loads(text)
		self.assertEqual(verdict["outcome"], "pass")

		def other(**fields):
			return json.dumps(verdict | fields)

		green = "PASS: models/booking.use: 5 distinct states; checked: "
		red = "FAIL: models/booking.use: "
		# name: (the verdict and the cfg that the fake USE writes, its exit status, how the last line starts)
		cases = {
			"a real pass": (text, cfg, 0, green + "NotOversold, NotNegative"),
			"a pass that checked a property": (text, "PROPERTY Sold\n", 0, green + "Sold"),
			"a pass that checked deadlock": (text, "CHECK_DEADLOCK TRUE\n", 0, green + "deadlock"),
			"no verdict, after an earlier pass": (None, None, 0, "NOT CHECKED: models/booking.use: USE exited 0"),
			"generated": (other(outcome="generated"), cfg, 0, red + "generated, USE exited 0"),
			"partial_pass with status 0": (other(outcome="partial_pass"), cfg, 0, red + "partial_pass, USE exited 0"),
			"schema 2": (other(schema=2), cfg, 0, red + "pass, USE exited 0"),
			"exit_status 3": (other(exit_status=3), cfg, 0, red + "pass, USE exited 0"),
			"invalid JSON": (text.rstrip().removesuffix("}"), cfg, 0, red + "unreadable verdict, USE exited 0"),
			"a pass, but USE exits 1": (text, cfg, 1, red + "pass, USE exited 1"),
		}
		for number, (name, (written, checks, status, says)) in enumerate(cases.items()):
			with self.subTest(name):
				folder = self.folder(f"fake{number}", use_home=False)
				fake = os.path.join(folder, "tools", "use-7.5.0", "bin", "use")
				os.makedirs(os.path.dirname(fake))
				script = ["#!/usr/bin/env bash", "touch fake-ran"]
				if written is not None:
					write(os.path.join(folder, "written.json"), written)
					write(os.path.join(folder, "written.cfg"), checks)
					script += ["cp written.json out/booking/tla-verdict.json", "cp written.cfg out/booking/Booking.cfg"]
				write(fake, "\n".join(script + [f"exit {status}", ""]))
				os.chmod(fake, 0o755)
				if written is None:  # the files of an earlier pass are in out/
					os.makedirs(os.path.join(folder, "out", "booking"))
					write(os.path.join(folder, "out", "booking", "tla-verdict.json"), text)
					write(os.path.join(folder, "out", "booking", "Booking.cfg"), cfg)
				done = bash("./check-model.sh models/booking.use", folder)
				self.assertTrue(os.path.exists(os.path.join(folder, "fake-ran")), "the fake USE did not run\n" + tail(done))
				if says.startswith(green):
					self.assertEqual(done.returncode, 0, tail(done))
				else:
					self.assertNotEqual(done.returncode, 0, tail(done))
				self.assertTrue(done.stdout.rstrip().split("\n")[-1].startswith(says), tail(done))

	def test_a_misspelled_annotation_name_is_refused_as_the_guide_says(self):
		sentences = [s for line in self.guide_text.split("\n") for s in re.split(r"(?<=\.) +", line)
			if "misspelled annotation name" in s]
		self.assertEqual(len(sentences), 1, "the guide has one sentence about a misspelled annotation name")
		sentence = sentences[0]
		examples = [span for span in CODE_SPAN.findall(sentence) if span.startswith("@")]
		self.assertEqual(len(examples), 1, f"the sentence quotes one annotation: {sentence}")
		folder = self.folder("misspelled")
		model = os.path.join(folder, "models", "account.use")
		content, count = re.subn(re.escape('@tla(property="eventually")'), lambda _: examples[0], read(model))
		self.assertEqual(count, 1, "account.use has no correct annotation to replace")
		write(model, content)
		done = bash("./check-model.sh models/account.use", folder)
		with self.subTest("what the check does"):
			self.assertNotEqual(done.returncode, 0, tail(done))
			verdict = json.loads(read(os.path.join(folder, "out", "account", "tla-verdict.json")))
			self.assertEqual(verdict["outcome"], "refused", tail(done))
			self.assertEqual([r["code"] for r in verdict["refusals"]], ["SETTING_NOT_READ"], tail(done))
		with self.subTest("what the sentence says"):
			self.assertIn("`SETTING_NOT_READ`", sentence, "the sentence does not name the refusal code")

	def test_the_workflow_runs_only_commands_that_pass(self):
		steps = model_steps(self.workflow)
		self.assertTrue(steps, "the workflow runs no check-model.sh command")
		rows = parse(self.guide_text).rows
		job = self.folder("job")
		for step in steps:
			command = step["command"]
			where = f"check-models.yml:{self.workflow.count(chr(10), 0, step.start('command')) + 1}"
			with self.subTest(command):
				done = run_step(step, job)
				self.assertEqual(done.returncode, 0, f"{where}: {command}\n{tail(done)}")
				model = MODEL.search(command)
				self.assertIsNotNone(model, f"{where}: names no model")
				shown = [r.status for r in rows if r.model == model.group(1)]
				self.assertTrue(not shown or 0 in shown, f"{where}: the guide shows this model as red")


if __name__ == "__main__":
	unittest.main(verbosity=2)
