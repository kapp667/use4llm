"""Check where each input line of a USE script goes around a refused call: to the pause or to the shell.

The model has one class `C` with `x : Integer init: 0` and three operations that would add 1 to `x`: `op()` has a
false precondition, `po()` has a false postcondition and `ok()` is accepted. The query `rec` recurses without end, so
it ends in an internal error. A case is a file that holds one call, at
most 2 lines after it, and possibly a line or an `open` before it. The file is opened by the driver script, directly
or through 1 or 2 more files. A Python model of the stack of inputs says which input each line is read from, whether
the shell or the pause reads it and what USE prints. The check compares that with the real shell, line by line.

    python3 -I shell_pause_check.py check [--jar J] [--use-home H] [--keep DIR] [--jobs N]

Exit 0 and a PASS line when every case agrees; exit 1 and a FAIL list otherwise; exit 2 when USE could not be run.
"""

import argparse
import concurrent.futures
import itertools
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

MODEL = """model ShellPauseCheck

class C
attributes
  x : Integer init: 0
operations
  op()
    begin
      self.x := self.x + 1
    end
    pre no: false
  po()
    begin
      self.x := self.x + 1
    end
    post no: false
  rec(n : Integer) : Integer = self.rec(n + 1)
  ok()
    begin
      self.x := self.x + 1
    end
end
"""

# The call of each kind: its command, and the name of the condition that refuses it.
CALLS = {"pre": ("!c1.op()", "precondition", "op"), "post": ("!c1.po()", "postcondition", "po"),
	"ok": ("!c1.ok()", None, "ok")}
FOLLOWERS = {"query": "? self.x", "crash": "? self.rec(0)", "change": "!c1.x := 9", "c": "c"}
MAX_FOLLOWERS = 2
# The line or the file before the call in the same file.
PRECEDING = {"none": [], "line": ["? 1+1"], "open": ["open q.cmd"], "open2": ["open q2.cmd"], "openq": ["open -q q.cmd"]}
SHARED = {"q.cmd": ["? 1+1"], "q2.cmd": ["open q.cmd"], **{"block_%s.cmd" % k: ["\\", CALLS[k][0]] for k in CALLS}}

HELP = ["", "Currently only commands starting with `?', `:', `help' or `info' are allowed.",
	"`c' continues the evaluation (i.e. unwinds the stack).", ""]


# A query that recurses without end is an internal error. The check drops the other lines of its report.
CRASH = ["INTERNAL ERROR"]
REPORT = re.compile(r"due to an error in the program|not be able to recover|grp-usedevel@|with a description of your|Program version: "
	r"|Stack trace: |\tat |\t\.\.\. ")


def without_report(lines):
	"""The transcript with one line for each internal error."""
	kept = []
	for line in lines:
		if line.startswith("INTERNAL ERROR: "):
			if kept[-1] == "":
				kept.pop()
			kept.append("INTERNAL ERROR")
		elif not REPORT.match(line):
			kept.append(line)
	return kept


def cases():
	"""(depth, preceding, form, kind, followers). A split block starts in a file opened here and ends in this file."""
	forms = [(p, f) for p in PRECEDING for f in ("line", "block")] + [(p, "split") for p in ("none", "line")]
	sequences = [s for n in range(MAX_FOLLOWERS + 1) for s in itertools.product(FOLLOWERS, repeat=n)]
	return [(depth, p, f, kind, after) for depth in (0, 1, 2) for p, f in forms for kind in CALLS for after in sequences]


def files_of(index, case):
	"""The files of one case. k<index>.cmd is the one the driver opens."""
	depth, preceding, form, kind, after = case
	call = CALLS[kind][0]
	part = {"line": [call], "block": ["\\", call, "."], "split": ["open block_%s.cmd" % kind, "."]}[form]
	names = ["k%d.cmd" % index, "d%d.cmd" % index, "e%d.cmd" % index][:depth + 1]
	files = {outer: ["open %s" % inner, "? c1.x"] for outer, inner in zip(names, names[1:])}
	files[names[-1]] = PRECEDING[preceding] + part + [FOLLOWERS[f] for f in after]
	return files


class Input:
	def __init__(self, name, lines, echo):
		self.name, self.lines, self.echo, self.next = name, lines, echo, 0

	def read(self, out):
		"""The next line, or None at the end. A file that was opened without -q prints each read with its name."""
		line = None
		if self.next < len(self.lines):
			line = self.lines[self.next]
			self.next += 1
		if self.echo:
			out.append("%s> %s" % (self.name, line or ""))
		return line


class Model:
	"""The shell: a stack of inputs. A line is read from the top one. A pause reads on from the input of the last line."""

	def __init__(self, files):
		self.files = files
		self.stack = [Input("main.cmd", files["main.cmd"], True)]
		self.last = None
		self.x = None
		self.out = []

	def line(self):
		while self.stack:
			self.last = self.stack[-1]
			line = self.last.read(self.out)
			if line is not None:
				return line
			self.stack.pop()
		return None

	def command(self):
		line = self.line()
		if line != "\\":
			return line
		block = []
		while (line := self.line()) not in (".", None):
			block.append(line)
		return "\n".join(block)

	def run(self):
		while (line := self.command()) is not None and line != "exit":
			self.execute(line)
		return self.out

	def execute(self, line):
		kinds = {command.strip(): kind for kind, (command, _, _) in CALLS.items()}
		if line.startswith("open -q "):
			self.stack.append(Input(line[8:], self.files[line[8:]], False))
		elif line.startswith("open "):
			self.stack.append(Input(line[5:], self.files[line[5:]], True))
		elif line == "reset":
			self.x = None
		elif line == "!new C('c1')":
			self.x = 0
		elif line == "? 1+1":
			self.out.append("-> 2 : Integer")
		elif line == "? c1.x":
			self.out.append("-> %d : Integer" % self.x)
		elif line in ("? self.x", "? self.rec(0)"):
			self.out.append("<input>:1:0: Undefined variable `self'.")
		elif line == "!c1.x := 9":
			self.x = 9
		elif line == "c":
			self.out.append("Error: Unknown command `c'. Try `help'.")
		elif kinds[line] == "ok":
			self.x += 1
		else:
			self.pause(kinds[line])

	def pause(self, kind):
		"""A refused call: inside it, `self.x` is the value at the refused condition and no line changes the state."""
		command, condition, name = CALLS[kind]
		inside = self.x + (1 if kind == "post" else 0)
		self.out += ["[Error] 1 %s in operation call `C::%s(self:c1)' does not hold:" % (condition, name),
			"  no: false", "    false : Boolean = false", "", "  call stack at the time of evaluation:",
			"    1. C::%s(self:c1) [caller: %s@<input>:1:0]" % (name, command[1:]), "",
			"+------------------------------------------------------------------+",
			"| Evaluation is paused. You may inspect, but not modify the state. |",
			"+------------------------------------------------------------------+"] + HELP
		while (line := self.last.read(self.out)) is not None and line != "c":
			self.out += {"? self.x": ["-> %d : Integer" % inside], "? self.rec(0)": CRASH}.get(line, HELP)
		self.out.append("Error: %s false in operation call `C::%s(self:c1)'." % (condition, name))


def segments(lines):
	"""The transcript cut before each case of the driver."""
	cut = [[]]
	for line in lines:
		if line == "main.cmd> reset":
			cut.append([])
		cut[-1].append(line)
	return cut


def run_batch(jar, use_home, folder, batch):
	"""Run the cases of one batch in one JVM. Returns (expected segments, actual segments, stdout)."""
	os.makedirs(folder)
	files = dict(SHARED)
	driver = []
	for index, case in batch:
		files.update(files_of(index, case))
		driver += ["reset", "!new C('c1')", "open k%d.cmd" % index, "? c1.x"]
	files["main.cmd"] = driver + ["exit"]
	for name, lines in list(files.items()) + [("model.use", [MODEL])]:
		with open(os.path.join(folder, name), "w", newline="\n") as f:
			f.write("\n".join(lines) + "\n")
	p = subprocess.run(["java", "-Djava.awt.headless=true", "-Djava.util.prefs.userRoot=" + folder,
		"-Djava.io.tmpdir=" + folder, "-jar", jar, "-H=" + use_home, "-nogui", "-nr", "model.use", "main.cmd"],
		cwd=folder, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
		timeout=600, check=False)
	with open(os.path.join(folder, "transcript.txt"), "w", newline="\n") as f:
		f.write(p.stdout)
	lines = without_report(p.stdout.splitlines())
	start = next((i for i, line in enumerate(lines) if line.startswith("main.cmd> ")), len(lines))
	return segments(Model(files).run()), segments(lines[start:]), p.stdout


def check(jar, use_home, keep, jobs):
	workdir = keep or tempfile.mkdtemp(prefix="verify-shell-pause-")
	all_cases = list(enumerate(cases()))
	batches = [all_cases[i::jobs] for i in range(jobs)]
	t0 = time.time()
	with concurrent.futures.ThreadPoolExecutor(jobs) as pool:
		results = list(pool.map(lambda ib: run_batch(jar, use_home, os.path.join(workdir, "batch%d" % ib[0]), ib[1]),
			enumerate(batches)))
	seconds = time.time() - t0
	failures = []
	for number, (batch, (want, got, stdout)) in enumerate(zip(batches, results)):
		if len(got) == 1:
			print("USE did not run the script:\n%s" % stdout[:2000])
			return 2
		for i, (index, case) in enumerate(batch, 1):
			have = got[i] if i < len(got) else []
			if have != want[i]:
				at = next((n for n, (a, b) in enumerate(zip(want[i], have)) if a != b), min(len(want[i]), len(have)))
				failures.append("batch%d k%d.cmd depth=%d before=%s form=%s call=%s after=%s: line %d is %r, the model says %r"
					% (number, index, *case[:4], ",".join(case[4]) or "-", at + 1,
					have[at] if at < len(have) else None, want[i][at] if at < len(want[i]) else None))
		if len(got) > len(want):
			failures.append("batch%d: USE ran %d more cases than the script holds" % (number, len(got) - len(want)))
	if not keep:
		shutil.rmtree(workdir, ignore_errors=True)
	if failures:
		print("FAIL %d findings over %d scripts (%.0fs)" % (len(failures), len(all_cases), seconds))
		for f in failures[:20]:
			print("  " + f[:300])
		if len(failures) > 20:
			print("  ... %d more" % (len(failures) - 20))
		return 1
	print("PASS %d scripts (a refused or accepted call at depth 0 to 2, plain, in a block or in a block split over two"
		" files, then at most %d of %s) in %.0fs" % (len(all_cases), MAX_FOLLOWERS, ", ".join(FOLLOWERS), seconds))
	return 0


def main():
	ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
	sub = ap.add_subparsers(dest="cmd", required=True)
	c = sub.add_parser("check")
	c.add_argument("--jar", default=DEFAULT_JAR)
	c.add_argument("--use-home", default=os.environ.get("USE_HOME"))
	c.add_argument("--keep", help="folder that keeps one folder per batch, with its scripts and transcript.txt")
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
