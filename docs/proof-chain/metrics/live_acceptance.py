"""Run the TLA+ plugin's `tla` command on each USE example with operations and record its answer.

Usage: python3 -I live_acceptance.py REPO USE_HOME WORK > live-acceptance.tsv

REPO is the repository root. USE_HOME is the folder that `bazel build //use-assembly:use_home`
writes, `bazel-bin/use-assembly/use_home`. WORK is an empty scratch folder, kept for the raw outputs.
Each model runs twice in its own folder under WORK, as `use -nogui -nr [-q] <model> cmds.cmd`, where
cmds.cmd holds the one line `tla out`. The run without `-q` gives the transcript, because `-q` prints
nothing. The run with `-q` gives the exit status that a CI job sees. The command translates the model
and writes the spec. It does not run TLC.

Each model also runs from a copy of the model with the line `@tla(objects="1")` before each
class declaration. A plain USE model has no `@tla` setting, and the plugin refuses a class without
an `objects` setting. The annotated run shows what the plugin refuses once that setting is given.

A model is `accepted` when the run printed no error line and wrote a `.tla` file under `out/`.
It is `refused` when the plugin printed at least one `Error: tla: <CODE>` line, and `use_error`
when USE itself printed an error before the plugin ran.
"""
import os
import re
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import use_corpus as u  # noqa: E402

PREFIX = "use-core/src/main/"
REFUSAL = re.compile(r"^Error: tla: ([A-Z_]+)\b", re.M)
TIMEOUT_S = 300
CLASS = re.compile(r"^(\s*)((abstract\s+)?class\s+\w+)", re.M)


def models(repo):
	files = subprocess.run(["git", "-C", repo, "ls-files", "*.use"], capture_output=True, text=True, check=True).stdout.split()
	for f in sorted(files):
		if not f.startswith(PREFIX):
			continue
		with open(os.path.join(repo, f), encoding="utf-8", errors="ignore") as h:
			if u.OPS.search(u.strip_comments(h.read())):
				yield f


def run(repo, use_home, work, model, annotate):
	folder = os.path.join(work, ("annotated__" if annotate else "") + model.replace("/", "__"))
	os.makedirs(folder, exist_ok=True)
	source = os.path.join(repo, model)
	if annotate:
		with open(source, encoding="utf-8", errors="ignore") as h:
			text = CLASS.sub(lambda m: f'{m.group(1)}@tla(objects="1")\n{m.group(1)}{m.group(2)}', h.read())
		source = os.path.join(folder, os.path.basename(model))
		with open(source, "w", encoding="utf-8") as h:
			h.write(text)
	with open(os.path.join(folder, "cmds.cmd"), "w", encoding="utf-8") as h:
		h.write("tla out\n")
	def use(*flags):
		cmd = [
			"java", f"-Djava.util.prefs.userRoot={folder}", f"-Djava.io.tmpdir={folder}",
			"-jar", os.path.join(use_home, "lib", "use-gui.jar"), f"-H={use_home}",
			"-nogui", "-nr", *flags, source, "cmds.cmd",
		]
		return subprocess.run(cmd, cwd=folder, stdin=subprocess.DEVNULL, capture_output=True, text=True, timeout=TIMEOUT_S)

	try:
		p = use()
		quiet = use("-q")
	except subprocess.TimeoutExpired:
		return "-", "timeout", "", 0
	out = p.stdout + p.stderr
	with open(os.path.join(folder, "transcript.txt"), "w", encoding="utf-8") as h:
		h.write(out)
	codes = REFUSAL.findall(out)
	spec = os.path.isdir(os.path.join(folder, "out")) and any(n.endswith(".tla") for n in os.listdir(os.path.join(folder, "out")))
	if codes:
		status = "refused"
	elif spec and "Error" not in out.replace("Picked up", ""):
		status = "accepted"
	else:
		status = "use_error"
	return str(quiet.returncode), status, ",".join(sorted(set(codes))), len(codes)


def main():
	repo, use_home, work = (os.path.abspath(a) for a in sys.argv[1:4])
	print("model\tplain_exit\tplain_status\tannotated_exit\tannotated_status\tannotated_codes\tannotated_refusals")
	for m in models(repo):
		plain = run(repo, use_home, work, m, False)
		exit_code, status, codes, n = run(repo, use_home, work, m, True)
		print(f"{m}\t{plain[0]}\t{plain[1]}\t{exit_code}\t{status}\t{codes}\t{n}", flush=True)


if __name__ == "__main__":
	main()
