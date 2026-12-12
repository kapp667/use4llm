"""Check the SOIL statement `await cond` and the shell command `resume N` in the real USE jar over every schedule
of a small producer and consumer system.

One object `s : S` holds a counter `n` and a sum `got`. A schedule starts at n = n0 for n0 in 0..2 and runs
SCHEDULE_LENGTH commands. Each command either starts a call (at most MAX_CALLS per schedule) or is `resume k`
for k from 1 to one past the last number given to a blocked call (at most MAX_CALLS). The j-th call of a
schedule (j = 0, 1, 2) passes w = 10^j, so `got` shows which calls finished. The operations:
    put()       self.n := self.n + 1
    take(w)     await self.n > 0; self.n := self.n - 1; self.got := self.got + w
    twice(w)    await self.n > 0; self.n := self.n - 1;
                label Again: await self.n > 0; self.n := self.n - 1; self.got := self.got + w
    guard(w)    self.got := self.got + w; if self.n < 2 then await self.n > 0; self.n := self.n - 1 end;
                self.got := self.got + w
    loop(w, k)  declare c : Integer; c := k; while c > 0 do await self.n > 0; self.n := self.n - 1;
                c := c - 1 end; self.got := self.got + w
Two scopes run in the same USE run. The slice scope starts calls of put, take and twice. The nested scope starts
calls of put, guard, loop(w, 1) and loop(w, 2), whose awaits sit in an if branch and in a while body.
A Python interpreter of the semantics in the await spec predicts, for every command, the exact lines USE prints
(nothing, a block, a finish or an error) and the state (n, got) after it, and the list `resume` prints at the
end of the schedule. One run of the USE shell reads one command file: for each schedule `reset`, the setup, each
command followed by `?Tuple{n = s.n, got = s.got}`, then `resume`.
    output  a command printed other lines than the interpreter predicts
    state   the state after a command differs from the interpreter's
    list    `resume` at the end of a schedule lists other blocked calls

    python3 -I await_check.py check [--jar J] [--use-home H] [--keep DIR]

Exit 0 and a PASS line when every command agrees; exit 1 and a FAIL list otherwise; exit 2 when USE could not
be run or its transcript could not be read.
"""

import argparse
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
DEFAULT_JAR = os.path.join(REPO, "use-gui", "target", "use-gui.jar")
CMD_NAME = "cmds.cmd"
STARTS = range(3)
SCHEDULE_LENGTH = 5
MAX_CALLS = 3
RUN_TIMEOUT = 300
COND = "(self.n > 0)"
QUERY = "?Tuple{n = s.n, got = s.got}"

MODEL = """model AwaitCheck

class S
attributes
  n : Integer
  got : Integer
operations
  put()
  begin
    self.n := self.n + 1
  end
  take(w : Integer)
  begin
    await self.n > 0;
    self.n := self.n - 1;
    self.got := self.got + w
  end
  twice(w : Integer)
  begin
    await self.n > 0;
    self.n := self.n - 1;
    label Again: await self.n > 0;
    self.n := self.n - 1;
    self.got := self.got + w
  end
  guard(w : Integer)
  begin
    self.got := self.got + w;
    if self.n < 2 then
      await self.n > 0;
      self.n := self.n - 1
    end;
    self.got := self.got + w
  end
  loop(w : Integer, k : Integer)
  begin
    declare c : Integer;
    c := k;
    while c > 0 do
      await self.n > 0;
      self.n := self.n - 1;
      c := c - 1
    end;
    self.got := self.got + w
  end
end
"""

def await_n(it):
	"""`await self.n > 0`: the call stops here while n is 0. A resume runs on only once n > 0."""
	while it.n <= 0:
		yield


def put(it, w):
	it.n += 1
	yield from ()


def take(it, w):
	yield from await_n(it)
	it.n -= 1
	it.got += w


def twice(it, w):
	yield from await_n(it)
	it.n -= 1
	yield from await_n(it)
	it.n -= 1
	it.got += w


def guard(it, w):
	it.got += w
	if it.n < 2:
		yield from await_n(it)
		it.n -= 1
	it.got += w


def loop(it, w, k):
	c = k
	while c > 0:
		yield from await_n(it)
		it.n -= 1
		c -= 1
	it.got += w


# kind -> (body, call text); a body is a generator that yields at each await whose condition is false
KINDS = {
	"put": (put, lambda w: "!s.put()"),
	"take": (take, lambda w: "!s.take(%d)" % w),
	"twice": (twice, lambda w: "!s.twice(%d)" % w),
	"guard": (guard, lambda w: "!s.guard(%d)" % w),
	"loop1": (lambda it, w: loop(it, w, 1), lambda w: "!s.loop(%d, 1)" % w),
	"loop2": (lambda it, w: loop(it, w, 2), lambda w: "!s.loop(%d, 2)" % w),
}

# scope name -> the kinds its schedules start
SCOPES = {"slice": ("put", "take", "twice"), "nested": ("put", "guard", "loop1", "loop2")}


def call_text(kind, j):
	return KINDS[kind][1](10 ** j)


class Interp:
	"""The spec's semantics for one schedule. A blocked call is (kind, j, its suspended body).
	The body runs on from just after the await it stopped at, so an enclosing while re-tests its condition."""

	def __init__(self, n0):
		self.n, self.got, self.started, self.blocked, self.next_id = n0, 0, 0, {}, 1

	def run(self, ident, kind, j, body):
		"""Run the body up to the next false await or its end. Returns the lines it prints."""
		try:
			next(body)
		except StopIteration:
			return [] if ident is None else ["Call %d %s finished." % (ident, call_text(kind, j))]
		if ident is None:
			ident, self.next_id = self.next_id, self.next_id + 1
		self.blocked[ident] = (kind, j, body)
		return ["Call %d %s blocked at await %s." % (ident, call_text(kind, j), COND)]

	def step(self, cmd):
		if cmd[0] == "start":
			j, self.started = self.started, self.started + 1
			return self.run(None, cmd[1], j, KINDS[cmd[1]][0](self, 10 ** j))
		k = cmd[1]
		if k not in self.blocked:
			return ["Error: No blocked call %d." % k]
		kind, j, body = self.blocked[k]
		if self.n <= 0:
			return ["Error: Call %d %s is still blocked: `%s' is false." % (k, call_text(kind, j), COND)]
		del self.blocked[k]
		return self.run(k, kind, j, body)

	def command(self, cmd):
		if cmd[0] == "start":
			return call_text(cmd[1], self.started)
		return "resume %d" % cmd[1]

	def listing(self):
		"""Blocking order: a call that blocks again after a resume moves to the end of the list."""
		if not self.blocked:
			return ["No blocked calls."]
		return ["Call %d %s blocked at await %s." % (i, call_text(kind, j), COND)
			for i, (kind, j, _) in self.blocked.items()]


def choices(it, kinds):
	out = [("start", kind) for kind in kinds] if it.started < MAX_CALLS else []
	return out + [("resume", k) for k in range(1, min(it.next_id, MAX_CALLS) + 1)]


def build_cases():
	"""Every schedule of SCHEDULE_LENGTH commands from each start, with its predicted outputs and states.
	Shorter schedules are prefixes of these, and the state is checked after every command."""
	cases = []

	def walk(kinds, n0, prefix):
		if len(prefix) == SCHEDULE_LENGTH:
			it, steps = Interp(n0), []
			for cmd in prefix:
				text = it.command(cmd)
				steps.append((text, it.step(cmd), "-> Tuple{n=%d,got=%d} : Tuple(n:Integer,got:Integer)"
					% (it.n, it.got)))
			cases.append((n0, steps, it.listing()))
			return
		it = Interp(n0)
		for cmd in prefix:
			it.step(cmd)
		for cmd in choices(it, kinds):
			walk(kinds, n0, prefix + [cmd])

	for kinds in SCOPES.values():
		for n0 in STARTS:
			walk(kinds, n0, [])
	return cases


def build_commands(cases):
	cmds = []
	for n0, steps, _ in cases:
		cmds += ["reset", "!create s : S", "!s.n := %d" % n0, "!s.got := 0"]
		for text, _, _ in steps:
			cmds += [text, QUERY]
		cmds.append("resume")
	return cmds + ["exit"]


def run_use(jar, home, workdir, model, cmds):
	with open(os.path.join(workdir, "model.use"), "w", newline="\n") as f:
		f.write(model)
	with open(os.path.join(workdir, CMD_NAME), "w", newline="\n") as f:
		f.write("\n".join(cmds) + "\n")
	t0 = time.time()
	try:
		p = subprocess.run(["java", "-Djava.awt.headless=true", "-Djava.util.prefs.userRoot=" + workdir,
		"-Djava.io.tmpdir=" + workdir, "-jar", jar, "-H=" + home, "-nogui", "-nr",
			"model.use", CMD_NAME], cwd=workdir, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
			stderr=subprocess.STDOUT, text=True, timeout=RUN_TIMEOUT)
		out = p.stdout
	except subprocess.TimeoutExpired as e:
		with open(os.path.join(workdir, "transcript.txt"), "wb") as f:
			f.write(e.stdout or b"")
		return None, time.time() - t0
	with open(os.path.join(workdir, "transcript.txt"), "w", newline="\n") as f:
		f.write(out)
	return out, time.time() - t0


def answers(transcript, cmds):
	"""Output lines of each command, in order. Raises ValueError when the echoes do not match the commands."""
	prefix = CMD_NAME + "> "
	blocks = []
	for line in transcript.splitlines():
		if line.startswith("Picked up"):
			continue
		if line.startswith(prefix):
			blocks.append((line[len(prefix):], []))
		elif blocks:
			blocks[-1][1].append(line)
	if [b[0] for b in blocks] != cmds:
		raise ValueError("the commands USE echoed are not the commands sent (%d echoed, %d sent)"
			% (len(blocks), len(cmds)))
	return [b[1] for b in blocks]


def check(jar, home, keep):
	cases = build_cases()
	cmds = build_commands(cases)
	workdir = keep or tempfile.mkdtemp(prefix="verify-await-")
	os.makedirs(workdir, exist_ok=True)
	transcript, seconds = run_use(jar, home, workdir, MODEL, cmds)
	if transcript is None:
		print("FAIL USE did not finish in %ds (see %s/transcript.txt)" % (RUN_TIMEOUT, workdir))
		return 1
	if not transcript.lstrip().startswith(("USE version", "Picked up")):
		print("USE did not start; see %s/transcript.txt" % workdir)
		return 2
	try:
		outs = answers(transcript, cmds)
	except ValueError as e:
		print("cannot read the transcript: %s (see %s/transcript.txt)" % (e, workdir))
		return 2
	failures, pos = [], 0
	for n0, steps, listing in cases:
		pos += 4
		if any(outs[pos - 4:pos]):
			failures.append("setup: start %d printed %r" % (n0, [l for o in outs[pos - 4:pos] for l in o]))
		done = []
		for text, want_out, want_state in steps:
			got_out, got_state = outs[pos], outs[pos + 1]
			pos += 2
			done.append(text)
			tag = "start n=%d: %s" % (n0, "; ".join(done))
			if got_out != want_out:
				failures.append("output: %s printed %r, the interpreter says %r" % (tag, got_out, want_out))
			if got_state != [want_state]:
				failures.append("state: %s gives %r, the interpreter says %r" % (tag, got_state, want_state))
		if outs[pos] != listing:
			failures.append("list: start n=%d: %s; resume printed %r, the interpreter says %r"
				% (n0, "; ".join(done), outs[pos], listing))
		pos += 1
	if not keep:
		shutil.rmtree(workdir, ignore_errors=True)
	steps = sum(len(c[1]) for c in cases)
	if failures:
		print("FAIL %d findings over %d schedules (%.0fs)" % (len(failures), len(cases), seconds))
		for f in failures[:40]:
			print("  " + f[:400])
		if len(failures) > 40:
			print("  ... %d more" % (len(failures) - 40))
		return 1
	print("PASS %d schedules (%d commands of length %d, at most %d calls of %s, start n in 0..%d) "
		"in one USE run of %d commands, %.0fs" % (len(cases), steps, SCHEDULE_LENGTH, MAX_CALLS,
		" or ".join(", ".join(k) for k in SCOPES.values()), max(STARTS), len(cmds), seconds))
	return 0


def main():
	ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
	sub = ap.add_subparsers(dest="cmd", required=True)
	c = sub.add_parser("check")
	c.add_argument("--jar", default=DEFAULT_JAR)
	c.add_argument("--use-home", default=os.environ.get("USE_HOME"))
	c.add_argument("--keep", help="folder that keeps model.use, cmds.cmd and transcript.txt")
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
