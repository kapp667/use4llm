"""Check what a failed call leaves behind in the real USE shell.

A case is a nest of at most three calls. Each level is a query (Q) or a SOIL operation (S). A query calls only
queries, so the S levels come first. The first level is entered in one of four ways:
    eval     `?o1.f1(1)`, all levels are queries
    call     `!o1.f1()` for a SOIL operation, `!o1.r := o1.f1(1)` for a query
    step     the first level is a process, and `step o1` runs it
    resume   the first level is a SOIL operation that blocks at `await`, and `resume 1` finishes it
At most one level fails, in one of these places:
    prefalse   a false precondition. A SOIL operation pauses the shell. A query is refused.
    prethrow   a precondition that cannot be evaluated
    early      a body that fails before its `await` (resume only)
    body       a body that fails after its callee returned
    postfalse  a false postcondition (SOIL operation and process only)
    postthrow  a postcondition that cannot be evaluated. A query is refused, a SOIL operation fails.
    noresult   a body that ends without its result (SOIL operation only)
Every case runs with and without an enclosing `openter` (a `step` is refused inside one, so it has one refusal
case per nest). After the case, probe commands read the open calls, the attributes, `oclIsEnabled()`, `step`,
`resume`, a new blocking call and `undo`. Before a `step`, `oclIsEnabled()` of the process is read as well.

A query that cannot be evaluated is `self.boom(0)`, whose precondition `z > 0` is false. Level k of a nest is on
object `ok` with `n = k`. It returns ten times the value of its callee plus its own `n`, read after the callee
returned, so a `self` that the callee left behind changes the value.

Python predicts the output of every command from the rule "a call that fails leaves no call, no variable and no
effect behind". The check compares each output with the prediction.

    python3 -I failed_call_check.py check [--jar J] [--use-home H] [--keep DIR] [--jobs N]

Exit 0 and a PASS line when every case agrees; exit 1 and a FAIL list otherwise; exit 2 when USE could not be run.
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
REPO = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
DEFAULT_JAR = os.path.join(REPO, "bazel-bin", "use-assembly", "use_home", "lib", "use-gui.jar")
CASES_PER_RUN = 90
MAX_DEPTH = 3

# The failing places of a level, by its kind. P is a process and R a SOIL operation that awaits.
KINDS = {
	"Q": ("prefalse", "prethrow", "body", "postthrow"),
	"S": ("prefalse", "prethrow", "body", "postfalse", "postthrow", "noresult"),
	"P": ("prefalse", "prethrow", "body", "postfalse", "postthrow"),
	"R": ("prefalse", "prethrow", "early", "body", "postfalse", "postthrow", "noresult"),
}

SPECTATOR = """class Sp
attributes
  r : Integer
  f : Boolean
operations
  legacy()
  waits()
  begin
    await self.f;
    self.r := self.r
  end
  process run()
  begin
    label A: self.r := self.r;
    label B: self.r := self.r
  end
end
"""


def shapes(first):
	"""The nests whose first level is `first`: then S levels, then Q levels, at most MAX_DEPTH in all."""
	for n in range(MAX_DEPTH):
		for s in range(n, -1, -1):
			if first != "Q" or s == 0:
				yield first + "S" * s + "Q" * (n - s)


def chains():
	"""Every (entry, shape, failing level or 0, failing place)."""
	for entry, firsts in (("eval", "Q"), ("call", "SQ"), ("step", "P"), ("resume", "R")):
		for first in firsts:
			for shape in shapes(first):
				yield entry, shape, 0, None
				for level, kind in enumerate(shape, 1):
					for place in KINDS[kind]:
						yield entry, shape, level, place


def cases():
	"""Every (chain number, chain, inside openter)."""
	for number, chain in enumerate(chains()):
		entry, _, level, _ = chain
		yield number, chain, False
		if entry != "step" or level == 0:
			yield number, chain, True


def value(shape, level=1):
	"""What level `level` of a nest returns: ten times the callee's value plus its own n."""
	return level if level == len(shape) else value(shape, level + 1) * 10 + level


def operation_text(chain, level):
	"""The operation of one level of a nest."""
	_, shape, failing, place = chain
	kind = shape[level - 1]
	place = place if level == failing else None
	last = level == len(shape)
	callee = None if last else "self.d.f%d(%s)" % (level + 1, "1" if shape[level] == "Q" else "")
	total = "self.n" if last else "%s * 10 + self.n" % callee
	pre = {"prefalse": "kq%d > 5" % level if kind == "Q" else "self.n > 1000", "prethrow": "self.boom(0) > 0"}.get(place)
	post = {"postfalse": "self.n > 1000", "postthrow": "self.boom(0) > 0"}.get(place)
	lines = []
	if kind == "Q":
		if place == "body":
			total = "(%s) + self.boom(0)" % total
		lines.append("  f%d(kq%d : Integer) : Integer = %s" % (level, level, total))
	else:
		body = [] if last else ["v := %s" % callee]
		body.append("self.r := %s" % ("self.n" if last else "v * 10 + self.n"))
		if place == "body":
			body.append("self.w := self.boom(0)")
		if kind != "P":
			if place != "noresult":
				body.append("result := self.r")
			body.insert(0, "self.w := self.w + 1")
		if kind == "R":
			early = ["self.w := self.boom(0)"] if place == "early" else []
			body[1:1] = early + ["await self.f"]
		declare = [] if last else ["declare v : Integer"]
		if kind == "P":
			body = ["label A: self.w := self.w + 1"] + body + ["label B: self.w := self.w + 10"]
			lines.append("  process run()")
		else:
			lines.append("  f%d() : Integer" % level)
		lines += ["  begin", "    " + ";\n    ".join(declare + body), "  end"]
	if pre:
		lines.append("    pre p: %s" % pre)
	if post:
		lines.append("    post q: %s" % post)
	return "\n".join(lines)


def class_text(number, chain):
	"""The class of the objects of one nest. Level k runs on object `ok` and calls the next level on `ok.d`."""
	lines = ["class K%d" % number, "attributes", "  n : Integer", "  r : Integer", "  w : Integer", "  f : Boolean",
		"  d : K%d" % number, "operations", "  boom(z : Integer) : Integer = z", "    pre pz: z > 0"]
	lines += [operation_text(chain, level) for level in range(1, len(chain[1]) + 1)]
	return "\n".join(lines + ["end"]) + "\n"


class Script:
	"""The commands of the cases of one run, each with the output lines that the rule predicts."""

	def __init__(self):
		self.steps = []
		self.case = None

	def add(self, command, *expected):
		self.steps.append((self.case, command, list(expected)))

	def ignore(self, command):
		"""A command whose output depends on whether the case before left the shell paused."""
		self.steps.append((self.case, command, None))


def operation(number, level, kind):
	return "K%d::%s" % (number, "run" if kind == "P" else "f%d" % level)


def call_text(number, shape, level):
	arguments = ", kq%d:1" % level if shape[level - 1] == "Q" else ""
	return "`%s(self:o%d%s)'" % (operation(number, level, shape[level - 1]), level, arguments)


def fails(chain):
	"""Whether the case fails. A query whose postcondition cannot be evaluated is refused."""
	return chain[2] > 0


def refused(number, chain):
	"""Why USE refuses a query in a failing case, or None when no query is refused."""
	_, shape, level, place = chain
	kind = shape[level - 1]
	if place == "noresult" or (kind != "Q" and place in ("prefalse", "postfalse")):
		return None
	boom = "Precondition `pz' of operation call `K%d::boom(self:o%d, z:0)' does not hold: (z > 0)." % (number, level)
	condition = {"prefalse": "Precondition `p' of operation call %s does not hold: (kq%d > 5)." % (call_text(number, shape, level), level),
		"prethrow": "Precondition `p' of operation call %s cannot be evaluated: %s" % (call_text(number, shape, level), boom),
		"postthrow": "Postcondition `q' of operation call %s cannot be evaluated: %s" % (call_text(number, shape, level), boom)}
	return condition.get(place, boom) if kind == "Q" or place == "prethrow" else boom


def refusal(number, chain):
	"""The line that reports a refused query, without the indented one, or None when the command fails in another way."""
	entry, shape, level, place = chain
	reason = refused(number, chain)
	kind = shape[level - 1]
	# A SOIL operation whose postcondition cannot be evaluated pauses like one whose postcondition is false.
	if reason is None or (kind != "Q" and place == "postthrow"):
		return None
	if kind == "Q":
		if entry == "eval":
			return "-> Could not evaluate. " + reason
		first = shape.index("Q") + 1
		expression = "o1.f1(1)" if first == 1 else "self.d.f%d(1)" % first
	elif place == "prethrow":
		return "Error: " + reason
	else:
		expression = "self.boom(0)"
	return "Error: Evaluation of expression `%s' failed due to following reason:" % expression


def ask_enabled(script, number, chain):
	"""`?o1.oclIsEnabled()` before a step that fails: it refuses with the reason when the tried step refuses a query."""
	_, shape, level, place = chain
	# The tried step pauses the shell at a false condition of a SOIL operation or a process, and at a postcondition of
	# one that cannot be evaluated.
	if shape[level - 1] != "Q" and place in ("prefalse", "postfalse", "postthrow"):
		return
	reason = refused(number, chain)
	script.add("?o1.oclIsEnabled()", "-> Could not evaluate. " + reason if reason else "-> false : Boolean")


def failing_command(script, command, number, chain, tail="", after=(), opened=()):
	"""A command that runs into the failing place of the case, and what follows when it pauses the shell.

	`tail` ends the message of the refusal and `after` are the lines that follow it.
	"""
	_, shape, level, place = chain
	message = refusal(number, chain)
	if message:
		# The reason of a failed statement is an indented line, and so is the tail after it.
		script.add(command, message + (tail if message.startswith("Error: Pre") else ""), *after)
		return
	if place == "noresult":
		script.add(command, "Error: Result value of type `Integer' required on exit of operation `%s'.%s"
			% (operation(number, level, shape[level - 1]), tail), *after)
		return
	script.add(command, "PAUSED")
	stack = ["%d. %s" % (i + len(opened), operation(number, i, shape[i - 1])) for i in range(level, 0, -1)]
	script.add("info opstack", *stack, *opened)
	script.add("c", "Error: %scondition false in operation call %s.%s"
		% ("pre" if place == "prefalse" else "post", call_text(number, shape, level), tail), *after)


def run_case(script, number, chain, inside):
	"""The commands of one case and its probes."""
	entry, shape, level, place = chain
	depth = len(shape)
	levels = range(1, depth + 1)
	script.ignore("c")
	script.add("reset")
	script.add("!create sp : Sp")
	script.add("!sp.r := 0")
	script.add("!sp.f := false")
	for i in levels:
		script.add("!create o%d : K%d" % (i, number))
		script.add("!o%d.n := %d" % (i, i))
		script.add("!o%d.r := 0" % i)
		script.add("!o%d.w := 0" % i)
		script.add("!o%d.f := false" % i)
	for i in range(1, depth):
		script.add("!o%d.d := o%d" % (i, i + 1))
	opened = ("1. Sp::legacy",) if inside else ()
	if inside:
		script.add("!openter sp legacy()")
	script.add("!sp.r := 7")

	r = {i: 0 for i in levels}
	w = {i: 0 for i in levels}
	position = "A" if entry == "step" else None
	blocked = 0

	def succeed():
		"""The effects of a nest that runs to its end."""
		for i in levels:
			if shape[i - 1] != "Q":
				r[i] = value(shape, i)
				w[i] = 1

	if entry == "eval":
		command = "?o1.f1(1)"
		if fails(chain):
			failing_command(script, command, number, chain)
		else:
			script.add(command, "-> %d : Integer" % value(shape))
	elif entry == "call":
		command = "!o1.r := o1.f1(1)" if shape[0] == "Q" else "!o1.f1()"
		if fails(chain):
			failing_command(script, command, number, chain, opened=opened)
		else:
			script.add(command)
			succeed()
			if shape[0] == "Q":
				r[1] = value(shape)
	elif entry == "step":
		if inside:
			script.add("step o1", "Error: Cannot step o1 while an operation call is open.")
		elif level == 1 and place in ("postfalse", "postthrow"):
			# The postcondition of a process is checked when its last step ends it.
			script.add("?o1.oclIsEnabled()", "-> true : Boolean")
			script.add("step o1", "Process o1 at label B.")
			succeed()
			position = "B"
			ask_enabled(script, number, chain)
			failing_command(script, "step o1", number, chain)
		elif fails(chain):
			ask_enabled(script, number, chain)
			# A process whose own precondition is false never started, so there is no step to report as undone.
			tail = "" if level == 1 and place in ("prefalse", "prethrow") else " The step of o1 is undone."
			failing_command(script, "step o1", number, chain, tail=tail)
		else:
			script.add("?o1.oclIsEnabled()", "-> true : Boolean")
			script.add("step o1", "Process o1 at label B.")
			script.add("step o1", "Process o1 is done.")
			succeed()
			w[1] = 11
			position = "done"
	else:
		command = "!o1.f1()"
		reaches_await = not (level == 1 and place in ("prefalse", "prethrow", "early"))
		if not reaches_await:
			failing_command(script, command, number, chain, opened=opened)
		elif inside:
			script.add(command, "Error: Call `o1.f1()' blocked at `await self.f' inside another call or a compound command."
				" Only a call that is a whole shell command can block.")
		else:
			script.add(command, "Call 1 !o1.f1() blocked at await self.f.")
			blocked = 1
			w[1] = 1
			script.add("!o1.f := true")
			if fails(chain):
				failing_command(script, "resume 1", number, chain,
					after=("Call 1 !o1.f1() is discarded; the commands it ran before stay.",))
			else:
				script.add("resume 1", "Call 1 !o1.f1() finished.")
				succeed()

	# The statement before the failed one is the one that `undo` takes back.
	if entry in ("eval", "call") and fails(chain):
		script.add("undo")
		script.add("?sp.r", "-> 0 : Integer")
	script.add("info opstack", *(opened or ("no active operations.",)))
	state = ",".join("o%d.r,o%d.w" % (i, i) for i in levels)
	script.add("?Sequence{%s}" % state, "-> Sequence{%s} : Sequence(Integer)" % ",".join("%d,%d" % (r[i], w[i]) for i in levels))
	script.add("?sp.oclIsEnabled()", "-> Could not evaluate. oclIsEnabled() is evaluated only when no operation call or process step"
		" is open." if inside else "-> true : Boolean")
	own = []
	if entry == "step":
		# Every object of the class has the process. Only `o1` is stepped.
		own = ["Process o1 is done." if position == "done" else "Process o1 at label %s." % position]
		own += ["Process o%d at label A." % i for i in levels if i > 1]
	script.add("step", *own, "Process sp at label A.")
	script.add("resume", "No blocked calls.")
	if inside:
		script.add("step sp", "Error: Cannot step sp while an operation call is open.")
		script.add("!sp.waits()", "Error: Call `sp.waits()' blocked at `await self.f' inside another call or a compound command."
			" Only a call that is a whole shell command can block.")
		script.add("!opexit")
		script.add("info opstack", "no active operations.")
	else:
		script.add("step sp", "Process sp at label B.")
		call = blocked + 1
		script.add("!sp.waits()", "Call %d !sp.waits() blocked at await self.f." % call)
		script.add("!sp.f := true")
		script.add("resume %d" % call, "Call %d !sp.waits() finished." % call)


# Lines of a report that the prediction does not spell out.
NOISE = re.compile(r"^(\s.*|\[Warning\] .*|\[Error\] .*|\+-+\+|`c' continues .*|INTERNAL ERROR: .*|due to an error .*"
	r"|not be able to recover .*|grp-usedevel@.*|with a description .*|Program version: .*)?$")


def outputs(transcript):
	"""The (command, output lines) pairs of a transcript, without the noise of the reports."""
	pairs = []
	for line in transcript.splitlines():
		if line.startswith("cmds.cmd> "):
			pairs.append((line[len("cmds.cmd> "):], []))
		elif pairs:
			pairs[-1][1].append(line)
	for _, lines in pairs:
		kept = []
		paused = any("Evaluation is paused" in line for line in lines)
		for line in lines:
			if "Evaluation is paused" in line:
				kept.append("PAUSED")
			elif NOISE.match(line) or (paused and line.startswith("Currently only commands")):
				continue
			else:
				kept.append(re.sub(r"^(\d+\. \S+?)\(.*$", r"\1", line))
		lines[:] = kept
	return pairs


def run_batch(jar, use_home, folder, batch):
	os.makedirs(folder)
	script = Script()
	classes = {}
	for number, chain, inside in batch:
		classes[number] = class_text(number, chain)
		script.case = (number, chain, inside)
		run_case(script, number, chain, inside)
	with open(os.path.join(folder, "model.use"), "w", newline="\n") as f:
		f.write("model FailedCallCheck\n\n" + SPECTATOR + "".join(classes.values()))
	with open(os.path.join(folder, "cmds.cmd"), "w", newline="\n") as f:
		f.write("".join(command + "\n" for _, command, _ in script.steps) + "exit\n")
	p = subprocess.run(["java", "-Djava.awt.headless=true", "-Djava.util.prefs.userRoot=" + folder,
		"-Djava.io.tmpdir=" + folder, "-jar", jar, "-H=" + use_home, "-nogui", "-nr", "model.use", "cmds.cmd"],
		cwd=folder, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
		timeout=240, check=False)
	with open(os.path.join(folder, "transcript.txt"), "w", newline="\n") as f:
		f.write(p.stdout)
	return script, outputs(p.stdout)


def findings(batch, script, pairs):
	"""One finding per case, at its first command whose output is not the predicted one."""
	found = {}
	for i, (case, command, expected) in enumerate(script.steps):
		echo, lines = pairs[i] if i < len(pairs) else (None, [])
		if case not in found and (echo != command or (expected is not None and lines != expected)):
			number, (entry, shape, level, place), inside = case
			name = "runs/%d K%d %s %s %s%s" % (batch, number, entry, shape, "%s at level %d" % (place, level) if level else "no failure",
				" inside openter" if inside else "")
			got = "no output, the run stopped" if echo != command else " | ".join(lines) or "(nothing)"
			found[case] = "%s: `%s` gave %s, the rule gives %s" % (name, command, got, " | ".join(expected or []) or "(nothing)")
	return list(found.values())


def check(jar, use_home, keep, jobs):
	workdir = keep or tempfile.mkdtemp(prefix="verify-failed-call-")
	every = list(cases())
	batches = [every[i:i + CASES_PER_RUN] for i in range(0, len(every), CASES_PER_RUN)]
	t0 = time.time()
	with concurrent.futures.ThreadPoolExecutor(jobs) as pool:
		results = list(pool.map(lambda ib: run_batch(jar, use_home, os.path.join(workdir, "runs", str(ib[0])), ib[1]),
			enumerate(batches)))
	seconds = time.time() - t0
	for i, (_, pairs) in enumerate(results):
		if not pairs:
			print("USE did not start on batch %d; see %s" % (i, os.path.join(workdir, "runs", str(i), "transcript.txt")))
			return 2
	failures = [f for i, (script, pairs) in enumerate(results) for f in findings(i, script, pairs)]
	if not keep:
		shutil.rmtree(workdir, ignore_errors=True)
	commands = sum(len(script.steps) for script, _ in results)
	if failures:
		print("FAIL %d findings over %d cases (%.0fs)" % (len(failures), len(every), seconds))
		for f in failures[:40]:
			print("  " + f[:400])
		if len(failures) > 40:
			print("  ... %d more" % (len(failures) - 40))
		return 1
	print("PASS %d cases (%d nests of at most %d calls, with and without openter), %d commands in %.0fs"
		% (len(every), len(list(chains())), MAX_DEPTH, commands, seconds))
	return 0


def main():
	ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
	sub = ap.add_subparsers(dest="cmd", required=True)
	c = sub.add_parser("check")
	c.add_argument("--jar", default=DEFAULT_JAR)
	c.add_argument("--use-home", default=os.environ.get("USE_HOME"))
	c.add_argument("--keep", help="folder that keeps the model, the commands and the transcript of each run")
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
