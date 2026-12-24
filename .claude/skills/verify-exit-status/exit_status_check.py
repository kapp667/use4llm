"""Check the exit status of `use -q` over every script of at most three events, in the real USE jar.

The model has one class `C` with an attribute `x` and the invariant `Small: self.x < 3`. A helper plugin, built
by this check from the source below, adds the shell command `report S`, which calls `Log.error(msg, S)` as the
TLA+ plugin does. A script is a prelude (`!create c : C`, `!c.x := 0`) and at most three events:
    good    `!c.x := 0`, the state satisfies the invariant
    bad     `!c.x := 5`, the state violates the invariant, so the final check fails
    err     an unknown shell command, an error with no status
    rep4    `report 4`, a statused error
    rep12   `report 12`, a statused error
    exit, q, quit   leave the shell. Events after it never run.
Python decides the status from the rule "2 if an error with no status was reported, else the largest status
reported, else 1 if the final check failed, else 0". The final check runs at the first exit, `q` or `quit`, or
at the end of the script. The check compares the status of each run with the rule.

    python3 -I exit_status_check.py check [--jar J] [--use-home H] [--keep DIR] [--jobs N]

Exit 0 and a PASS line when every script agrees; exit 1 and a FAIL list otherwise; exit 2 when USE could not be
run or the helper plugin could not be built.
"""

import argparse
import concurrent.futures
import itertools
import os
import shutil
import subprocess
import sys
import tempfile
import time

sys.dont_write_bytecode = True

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
DEFAULT_JAR = os.path.join(REPO, "bazel-bin", "use-assembly", "use_home", "lib", "use-gui.jar")
MAX_EVENTS = 3
STATUSES = (4, 12)

MODEL = """model ExitStatusCheck

class C
attributes
  x : Integer
end

constraints
context C inv Small: self.x < 3
"""

PRELUDE = ["!create c : C", "!c.x := 0"]

# Each event as its shell command. The last three leave the shell.
COMMANDS = {
	"good": "!c.x := 0",
	"bad": "!c.x := 5",
	"err": "nosuchcommand",
	**{"rep%d" % s: "report %d" % s for s in STATUSES},
	"exit": "exit",
	"q": "q",
	"quit": "quit",
}
LEAVING = ("exit", "q", "quit")

PLUGIN_XML = """<?xml version="1.0" encoding="UTF-8"?>
<?use version="3.1.0"?>
<plugin name="Report status" version="0.1" publisher="use4llm">
	<commands>
		<command class="statuscheck.ReportCommand" id="statuscheck.ReportCommand" shellcmd="report"
			label="Report a status" help="report &lt;status&gt;">
		</command>
	</commands>
</plugin>
"""

PLUGIN_ENTRY = """package statuscheck;

import org.tzi.use.runtime.IPlugin;
import org.tzi.use.runtime.IPluginRuntime;

public final class ReportPlugin implements IPlugin {
	@Override
	public String getName() {
		return "Report status";
	}

	@Override
	public void run(IPluginRuntime runtime) {
	}
}
"""

PLUGIN_JAVA = """package statuscheck;

import org.tzi.use.main.shell.runtime.IPluginShellCmd;
import org.tzi.use.runtime.shell.IPluginShellCmdDelegate;
import org.tzi.use.util.Log;

public final class ReportCommand implements IPluginShellCmdDelegate {
	@Override
	public void performCommand(IPluginShellCmd cmd) {
		int status = Integer.parseInt(cmd.getCmdArguments().trim());
		Log.error("status " + status, status);
	}
}
"""


def rule(error, largest, check_passed):
	"""The exit status of a quiet run, from the three facts of the run."""
	if error:
		return 2
	if largest:
		return largest
	return 0 if check_passed else 1


def predicted(script):
	"""The status the rule gives for a script of events: the state, the errors and the largest status up to the first exit."""
	bad = False
	error = False
	largest = 0
	for event in script:
		if event == "bad":
			bad = True
		elif event == "good":
			bad = False
		elif event == "err":
			error = True
		elif event.startswith("rep"):
			largest = max(largest, int(event[3:]))
		else:
			break
	return rule(error, largest, not bad)


def scripts():
	events = list(COMMANDS)
	for n in range(MAX_EVENTS + 1):
		yield from itertools.product(events, repeat=n)


def build_home(jar, use_home, workdir):
	"""A USE home whose only plugin is the helper: the release's folders but lib, and lib/plugins with the helper jar."""
	classes = os.path.join(workdir, "plugin-classes")
	os.makedirs(os.path.join(classes, "statuscheck"))
	sources = []
	for name, text in (("ReportCommand.java", PLUGIN_JAVA), ("ReportPlugin.java", PLUGIN_ENTRY)):
		sources.append(os.path.join(workdir, name))
		with open(sources[-1], "w", newline="\n") as f:
			f.write(text)
	with open(os.path.join(classes, "useplugin.xml"), "w", newline="\n") as f:
		f.write(PLUGIN_XML)
	javac = subprocess.run(["javac", "-nowarn", "-proc:none", "-cp", jar, "-d", classes, *sources],
		capture_output=True, text=True, check=False)
	if javac.returncode:
		return None, javac.stderr
	home = os.path.join(workdir, "home")
	os.makedirs(os.path.join(home, "lib", "plugins"))
	for entry in os.listdir(use_home):
		if entry != "lib":
			os.symlink(os.path.join(use_home, entry), os.path.join(home, entry))
	jar_tool = subprocess.run(["jar", "cfe", os.path.join(home, "lib", "plugins", "ReportStatus.jar"), "statuscheck.ReportPlugin",
		"-C", classes, "."],
		capture_output=True, text=True, check=False)
	if jar_tool.returncode:
		return None, jar_tool.stderr
	return home, ""


def run_script(jar, home, workdir, index, script, quiet=True):
	folder = os.path.join(workdir, "runs", str(index))
	os.makedirs(folder)
	with open(os.path.join(folder, "model.use"), "w", newline="\n") as f:
		f.write(MODEL)
	with open(os.path.join(folder, "cmds.cmd"), "w", newline="\n") as f:
		f.write("\n".join(PRELUDE + [COMMANDS[e] for e in script]) + "\n")
	p = subprocess.run(["java", "-Djava.awt.headless=true", "-Djava.util.prefs.userRoot=" + folder,
		"-Djava.io.tmpdir=" + folder, "-jar", jar, "-H=" + home, "-nogui", "-nr", *(["-q"] if quiet else []), "model.use", "cmds.cmd"],
		cwd=folder, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
		timeout=300, check=False)
	return p.returncode, p.stdout


def check(jar, use_home, keep, jobs):
	workdir = keep or tempfile.mkdtemp(prefix="verify-exit-status-")
	os.makedirs(workdir, exist_ok=True)
	home, error = build_home(jar, use_home, workdir)
	if home is None:
		print("cannot build the helper plugin: %s" % error)
		return 2
	# A quiet run prints nothing, so a run without -q shows that USE starts and loads the helper plugin.
	banner = run_script(jar, home, workdir, "start", ("rep4",), quiet=False)[1]
	if not banner.lstrip().startswith(("USE version", "Picked up")) or "status 4" not in banner:
		print("USE did not start with the helper plugin; see %s" % workdir)
		return 2
	cases = list(scripts())
	t0 = time.time()
	with concurrent.futures.ThreadPoolExecutor(jobs) as pool:
		results = list(pool.map(lambda ic: run_script(jar, home, workdir, ic[0], ic[1]), enumerate(cases)))
	seconds = time.time() - t0
	failures = []
	for script, (status, _) in zip(cases, results):
		want = predicted(script)
		if status != want:
			failures.append("status: %s exited %d, the rule gives %d" % (" ; ".join(script) or "(no event)", status, want))
	if not keep:
		shutil.rmtree(workdir, ignore_errors=True)
	if failures:
		print("FAIL %d findings over %d scripts (%.0fs)" % (len(failures), len(cases), seconds))
		for f in failures[:40]:
			print("  " + f[:300])
		if len(failures) > 40:
			print("  ... %d more" % (len(failures) - 40))
		return 1
	print("PASS %d scripts (at most %d events of %s, statuses %s, each run under -q) in %.0fs"
		% (len(cases), MAX_EVENTS, ", ".join(COMMANDS), ", ".join(map(str, STATUSES)), seconds))
	return 0


def main():
	ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
	sub = ap.add_subparsers(dest="cmd", required=True)
	c = sub.add_parser("check")
	c.add_argument("--jar", default=DEFAULT_JAR)
	c.add_argument("--use-home", default=os.environ.get("USE_HOME"))
	c.add_argument("--keep", help="folder that keeps the helper plugin, the home and one folder per script")
	c.add_argument("--jobs", type=int, default=min(8, os.cpu_count() or 1))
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
