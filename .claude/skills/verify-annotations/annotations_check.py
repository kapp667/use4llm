"""Check that USE loses no annotation in silence, over every short list of names and keys at every place, in the real USE jar.

One model has the 27 places where the grammar accepts an annotation. Each case fills one place and leaves the others
empty. It fills the place with one of these lists:
    names  0 to 3 annotations, each named `A` or `a`. Each one has a key `v` with its position as the value.
    keys   one annotation `@A` with 0 to 3 keys, each named `k` or `K`, with its position as the value.
That gives 15 lists of names and 15 lists of keys at each place, so 810 models. One run of the USE shell reads them all
with `open`. Python decides from the list alone:
    refuse  when a name or a key is repeated. `open` then prints one error per repeat, with the file, the line and the
            column of the repeated identifier, in the order of the text, and loads no model.
    accept  otherwise. `open` then loads the model, and `info model` prints the annotations of the list just before the
            element of the place, and no other annotation.
`info model` does not print data types and signals. At their five places the check compares only the output of `open`.

    python3 -I annotations_check.py check [--jar J] [--use-home H] [--keep DIR]

Exit 0 and a PASS line when every case agrees; exit 1 and a FAIL list otherwise; exit 2 when USE could not be run or
its transcript could not be read.
"""

import argparse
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
CMD_NAME = "cmds.cmd"
MAX_LENGTH = 3
NAMES = ("A", "a")
KEYS = ("k", "K")

# A line `@<place>` stands where the annotations of that place go.
MODEL = """@model
model Kinds
@enum
enum Colour { red, green }
@datatype
dataType Point
operations
  Point(px : Integer, py : Integer)
  @datatype-op
  sum() : Integer = self.px + self.py
constraints
  @datatype-inv
  inv dti: self.px >= 0
end
@signal
signal Sig
attributes
  @signal-attr
  a : Integer
constraints
  @signal-inv
  inv sigi: self.a > 0
end
@class
abstract class C
attributes
  @attr
  n : Integer init: 0
operations
  @op
  q() : Integer = self.n
    @post-inline
    post r: result = self.n
  @op-soil
  s()
  begin
    self.n := 1
  end
    @pre-inline
    pre p: self.n = 0
constraints
  @class-inv
  inv ci: self.n >= 0
end
class D
end
@assocclass
associationclass AC between
  @ac-end1
  C[*] role ac1
  @ac-end2
  D[*] role ac2
attributes
  @ac-attr
  w : Integer
operations
  @ac-op
  aq() : Integer = self.w
constraints
  @ac-inv
  inv aci: self.w > 0
end
@assoc
association R between
  @end1
  C[1] role r1
  @end2
  D[*] role r2
end
constraints
context C
  @ctx-inv
  inv xi: self.n < 9
context C::s()
  @ctx-pre
  pre cp: true
  @ctx-post
  post cq: true
"""

# Each place with the line that `info model` prints for its element, or None when it prints no such element.
PLACES = {
	"model": "model Kinds",
	"enum": "enum Colour {",
	"datatype": None,
	"datatype-op": None,
	"datatype-inv": "inv dti:",
	"signal": None,
	"signal-attr": None,
	"signal-inv": None,
	"class": "abstract class C",
	"attr": "n : Integer init : 0",
	"op": "q() : Integer =",
	"post-inline": "post r: (result = self.n)",
	"op-soil": "s()",
	"pre-inline": "pre p: (self.n = 0)",
	"class-inv": "inv ci:",
	"assocclass": "associationclass AC between",
	"ac-end1": "C[*] role ac1",
	"ac-end2": "D[*] role ac2",
	"ac-attr": "w : Integer",
	"ac-op": "aq() : Integer =",
	"ac-inv": "inv aci:",
	"assoc": "association R between",
	"end1": "C[1] role r1",
	"end2": "D[*] role r2",
	"ctx-inv": "inv xi:",
	"ctx-pre": "pre cp: true",
	"ctx-post": "post cq: true",
}

NAME_ERROR = "Annotation `@%s' is repeated. An element takes each annotation once."
KEY_ERROR = "Key `%s' is repeated in annotation `@%s'. An annotation takes each key once."


# Stands before each identifier that can be repeated, to find its position. No model has it.
MARK = "\x01"


class Case:
	"""One list at one place: the model, the errors that the rule gives and the annotations that the model must hold."""

	def __init__(self, kind, items, place):
		values = [(x, str(i + 1)) for i, x in enumerate(items)]
		if kind == "names":
			annotations = ['@%s%s(v="%s")' % (MARK, x, v) for x, v in values]
			# The third annotation stands on its own line, so that the lines of the errors differ too.
			lines = [" ".join(annotations[:2])] + annotations[2:] if annotations else []
			self.held = sorted((x, (("v", v),)) for x, v in values)
			messages = [NAME_ERROR % x for x in items]
		else:
			lines = ["@A(%s)" % ", ".join('%s%s="%s"' % (MARK, x, v) for x, v in values)]
			self.held = [("A", tuple(sorted(values)))]
			messages = [KEY_ERROR % (x, "A") for x in items]
		self.place = place
		self.tag = "%s: %s" % (place, " ".join(lines).replace(MARK, "") or "no annotation")
		marked = []
		for line in MODEL.splitlines():
			if not line.lstrip().startswith("@"):
				marked.append(line)
			elif line.strip() == "@" + place:
				marked += [line[:line.index("@")] + text for text in lines]
		pieces = ("\n".join(marked) + "\n").split(MARK)
		self.model = "".join(pieces)
		self.errors = []
		for i, x in enumerate(items):
			if x in items[:i]:
				before = "".join(pieces[:i + 1])
				self.errors.append("%d:%d: %s" % (before.count("\n") + 1, len(before) - before.rfind("\n") - 1, messages[i]))


def build_cases():
	kinds = (("names", NAMES), ("keys", KEYS))
	return [Case(kind, items, place) for place in PLACES for kind, alphabet in kinds
		for n in range(MAX_LENGTH + 1) for items in itertools.product(alphabet, repeat=n)]


def build_commands(cases):
	"""The commands of each case: `open`, then `info model` when the model must load and shows the place."""
	return [["open c%04d.use" % i] + (["info model"] if not c.errors and PLACES[c.place] else []) for i, c in enumerate(cases)]


def run_use(jar, home, workdir, cases, cmds):
	for i, c in enumerate(cases):
		with open(os.path.join(workdir, "c%04d.use" % i), "w", newline="\n") as f:
			f.write(c.model)
	with open(os.path.join(workdir, CMD_NAME), "w", newline="\n") as f:
		f.write("\n".join(cmds) + "\n")
	t0 = time.time()
	p = subprocess.run(["java", "-Djava.awt.headless=true", "-Djava.util.prefs.userRoot=" + workdir,
		"-Djava.io.tmpdir=" + workdir, "-jar", jar, "-H=" + home, "-nogui", "-nr",
		"c0000.use", CMD_NAME], cwd=workdir, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
		stderr=subprocess.STDOUT, text=True, timeout=600, check=False)
	with open(os.path.join(workdir, "transcript.txt"), "w", newline="\n") as f:
		f.write(p.stdout)
	return p.stdout, time.time() - t0


def answers(transcript, cmds):
	"""Output lines of each command, in order. Raises ValueError when the echoes do not match the commands."""
	prefix = CMD_NAME + "> "
	blocks = []
	for line in transcript.splitlines():
		if line.startswith(prefix):
			blocks.append((line[len(prefix):], []))
		elif blocks:
			blocks[-1][1].append(line)
	if [b[0] for b in blocks] != cmds:
		raise ValueError("the commands USE echoed are not the commands sent (%d echoed, %d sent)"
			% (len(blocks), len(cmds)))
	return [b[1] for b in blocks]


def printed_annotations(lines):
	"""The annotations that `info model` prints, by the line of the element that follows them. An element may have none."""
	found, pending = {}, []
	for line in map(str.strip, lines):
		m = re.fullmatch(r"@(\w+)\((.*)\)", line)
		if m:
			pending.append((m.group(1), tuple(sorted(re.findall(r'(\w+)="([^"]*)"', m.group(2))))))
		else:
			# An invariant with no annotation stands on the line of its context.
			line = re.sub(r"^context self : \w+ (?=inv )", "", line)
			found.setdefault(line, []).extend(pending)
			pending = []
	return found


def judge(case, path, outs):
	"""None when USE follows the rule on this case, else the finding."""
	opened = outs[0]
	want = ["compiling specification..."] + ["%s:%s" % (path, e) for e in case.errors] + ["done"]
	loaded = opened[-1:] if opened and opened[-1].startswith("Model Kinds (") else []
	if case.errors:
		if loaded:
			return "accept: %s is loaded, the rule refuses it" % case.tag
		if opened != want:
			return "errors: %s printed %r, the rule gives %r" % (case.tag, opened[1:-1], want[1:-1])
		return None
	if not loaded or opened[:-1] != want:
		return "refuse: %s printed %r, the rule accepts it" % (case.tag, opened)
	element = PLACES[case.place]
	if element is None:
		return None
	found = printed_annotations(outs[1])
	if element not in found:
		return "held: %s, `info model` has no line %r" % (case.tag, element)
	held = sorted(found.pop(element))
	if held != case.held:
		return "held: %s, `info model` prints %r at the element, the model has %r" % (case.tag, held, case.held)
	elsewhere = {line: annotations for line, annotations in found.items() if annotations}
	if elsewhere:
		return "held: %s, `info model` prints annotations at other elements: %r" % (case.tag, elsewhere)
	return None


def check(jar, home, keep):
	cases = build_cases()
	per_case = build_commands(cases)
	cmds = [c for group in per_case for c in group] + ["exit"]
	# USE prints the real path of an opened file.
	workdir = os.path.realpath(keep or tempfile.mkdtemp(prefix="verify-annotations-"))
	os.makedirs(workdir, exist_ok=True)
	transcript, seconds = run_use(jar, home, workdir, cases, cmds)
	if not transcript.lstrip().startswith(("USE version", "Picked up")):
		print("USE did not start; see %s/transcript.txt" % workdir)
		return 2
	try:
		outs = iter(answers(transcript, cmds))
	except ValueError as e:
		print("cannot read the transcript: %s (see %s/transcript.txt)" % (e, workdir))
		return 2
	failures = []
	for i, (case, group) in enumerate(zip(cases, per_case)):
		finding = judge(case, os.path.join(workdir, "c%04d.use" % i), [next(outs) for _ in group])
		if finding:
			failures.append(finding)
	if not keep:
		shutil.rmtree(workdir, ignore_errors=True)
	if failures:
		print("FAIL %d findings over %d models (%.0fs)" % (len(failures), len(cases), seconds))
		for f in failures[:40]:
			print("  " + f[:300])
		if len(failures) > 40:
			print("  ... %d more" % (len(failures) - 40))
		return 1
	refused = sum(1 for c in cases if c.errors)
	print("PASS %d models (%d places, up to %d names of %s and up to %d keys of %s; %d accepted, %d refused; annotations read "
		"back at %d places) in one USE run of %d commands, %.0fs" % (len(cases), len(PLACES), MAX_LENGTH, "/".join(NAMES), MAX_LENGTH,
		"/".join(KEYS), len(cases) - refused, refused, sum(1 for p in PLACES.values() if p), len(cmds), seconds))
	return 0


def main():
	ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
	sub = ap.add_subparsers(dest="cmd", required=True)
	c = sub.add_parser("check")
	c.add_argument("--jar", default=DEFAULT_JAR)
	c.add_argument("--use-home", default=os.environ.get("USE_HOME"))
	c.add_argument("--keep", help="folder that keeps the models, cmds.cmd and transcript.txt")
	a = ap.parse_args()
	if not a.use_home or not os.path.isfile(os.path.join(a.use_home, "etc", "use.properties")):
		print("set USE_HOME or pass --use-home: a USE 7.5.0 folder with etc/use.properties", file=sys.stderr)
		return 2
	if not os.path.isfile(a.jar):
		print("missing input: %s" % a.jar, file=sys.stderr)
		return 2
	return check(os.path.abspath(a.jar), os.path.abspath(a.use_home), a.keep and os.path.abspath(a.keep))


if __name__ == "__main__":
	sys.exit(main())
