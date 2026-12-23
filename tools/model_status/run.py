"""The nightly model status: run every USE model in the checkout through four tools and record the verdicts.

`bazel run //tools/model_status -- --out DIR [--previous latest.tsv] [--limit N]` starts one JVM per model and
tool, classifies each transcript (classify.py), writes DIR/latest.tsv and appends one entry to DIR/history.md
(history.py). A model verdict never fails the run: it fails only when the runner itself cannot work.
The exit status of a JVM is never read, because a plugin crash ends the shell with status 0 (issue #284).
"""
import argparse
import concurrent.futures
import datetime
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time

from python.runfiles import runfiles

import classify
import history

HOME_RUNFILES = "_main/use-assembly/use_home"
# The runfiles file of build/rules/junit.bzl test_tools: its first line is the bin folder of the hermetic JDK.
JDK_LISTING = "_main/tools/model_status/tools.txt"
SENTINEL = classify.SENTINEL_COMMAND
HEADER = "path\ttool\tstatus\tdetail\n"
COMMAND_FILE = "run.cmd"
# Companion scripts that end the shell themselves, or hold the expected output of the shell tests.
SHELL_EXIT = re.compile(r"^\s*(exit|quit|q)\s*$")


def workspace():
    root = os.environ.get("BUILD_WORKSPACE_DIRECTORY")
    if not root:
        sys.exit("model_status: run it with `bazel run //tools/model_status`, which sets BUILD_WORKSPACE_DIRECTORY")
    return root


def list_models(root, limit):
    out = subprocess.run(["git", "ls-files", "*.use"], cwd=root, check=True, capture_output=True, text=True).stdout
    models = sorted(line for line in out.splitlines() if line)
    return models[:limit] if limit else models


def companion_lines(root, model):
    """The commands that put the model in the state its author meant, or [] when it has no companion script."""
    stem = os.path.join(root, model[: -len(".use")])
    if os.path.isfile(stem + ".soil"):
        return [f"open {stem}.soil"]
    for suffix in (".cmd", ".in"):
        if os.path.isfile(stem + suffix):
            with open(stem + suffix, encoding="utf-8", errors="replace") as f:
                return [l.rstrip("\n") for l in f if not l.startswith("*") and not SHELL_EXIT.match(l)]
    return []


def command_file(root, model, tool, tmp):
    stem = os.path.join(root, model[: -len(".use")])
    if tool == "use":
        lines = companion_lines(root, model) + ["check"]
    elif tool == "mv":
        properties = stem + ".properties"
        lines = ["mv -validate" + (f" {properties}" if os.path.isfile(properties) else ""), "check"]
    elif tool == "filmstrip":
        lines = [f"filmstrip {os.path.join(tmp, 'fs.use')}"]
    elif tool == "tla":
        lines = [f"tla {os.path.join(tmp, 'out')}"]
    else:
        raise ValueError(tool)
    return "\n".join(lines + [SENTINEL]) + "\n"


def java_path(rf):
    """The java of the hermetic JDK. The CI container has none on PATH, so the runner starts this one by its path."""
    listing = rf.Rlocation(JDK_LISTING)
    if not listing or not os.path.isfile(listing):
        sys.exit("model_status: the JDK listing is not in the runfiles")
    with open(listing, encoding="utf-8") as f:
        bin_dir = f.readline().strip()
    java = rf.Rlocation(f"{bin_dir}/java")
    if not java or not os.path.isfile(java):
        sys.exit("model_status: the java of the JDK is not in the runfiles")
    return java


def run_jvm(java, home, root, model, tool, timeout):
    """One run in a temporary folder that is removed afterward. Returns (transcript, timed_out).

    The use run starts in a copy of the model's folder, subfolders included, so that a companion script
    finds its files by their bare names. Its own run.cmd is written into the copy and wins over a run.cmd
    next to the model. The other tools start in an empty folder that holds only run.cmd. Either way the
    checkout is only read: what a run writes never reaches it.
    """
    tmp = tempfile.mkdtemp(prefix="model-status-")
    try:
        work = os.path.join(tmp, "work")
        if tool == "use":
            shutil.copytree(os.path.dirname(os.path.join(root, model)), work)
        else:
            os.mkdir(work)
        with open(os.path.join(work, COMMAND_FILE), "w", encoding="utf-8") as f:
            f.write(command_file(root, model, tool, tmp))
        argv = [
            java, "-Djava.awt.headless=true", f"-Djava.io.tmpdir={tmp}",
            "-jar", os.path.join(home, "lib", "use-gui.jar"), f"-H={home}",
            "-nogui", "-nr", os.path.join(root, model), COMMAND_FILE,
        ]
        try:
            done = subprocess.run(argv, cwd=work, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                                  stderr=subprocess.STDOUT, timeout=timeout, text=True, errors="replace")
        except subprocess.TimeoutExpired:
            return "", True
        return done.stdout, False
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def judge(java, home, root, model, tool, timeout):
    transcript, timed_out = run_jvm(java, home, root, model, tool, timeout)
    if timed_out:
        # A timeout is retried once: a loaded runner is not a verdict on the model.
        transcript, timed_out = run_jvm(java, home, root, model, tool, timeout)
    return transcript, classify.classify(tool, transcript, timed_out)


def judge_model(java, home, root, model, timeout):
    """Four rows for one model. `use` goes first: a model that does not load is skipped by the other tools."""
    transcript, verdict = judge(java, home, root, model, "use", timeout)
    rows = [(model, "use", *verdict)]
    for tool in classify.TOOLS[1:]:
        if classify.is_load_failure(transcript):
            rows.append((model, tool, *classify.classify(tool, transcript, False)))
        else:
            rows.append((model, tool, *judge(java, home, root, model, tool, timeout)[1]))
    return rows


def render_tsv(rows):
    order = {tool: i for i, tool in enumerate(classify.TOOLS)}
    rows = sorted(rows, key=lambda r: (r[0], order[r[1]]))
    return HEADER + "".join(f"{path}\t{tool}\t{status}\t{detail}\n" for path, tool, status, detail in rows)


def read_text(path):
    try:
        with open(path, encoding="utf-8") as f:
            return f.read()
    except FileNotFoundError:
        return ""


def default_heading(root):
    head = subprocess.run(["git", "rev-parse", "--short=8", "HEAD"], cwd=root, check=True,
                          capture_output=True, text=True).stdout.strip()
    heading = f"## {datetime.datetime.now(datetime.timezone.utc):%Y-%m-%d}, TLA+ {head}"
    run_id = os.environ.get("GITHUB_RUN_ID")
    return heading + (f", run {run_id}" if run_id else "")


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--out", required=True, help="folder that holds latest.tsv and history.md")
    parser.add_argument("--previous", help="the latest.tsv to compare with; default: OUT/latest.tsv")
    parser.add_argument("--heading", help="the heading line of the history entry; default: date, short HEAD, run id")
    parser.add_argument("--limit", type=int, default=0, help="run only the first N models in path order")
    parser.add_argument("--workers", type=int, default=4)
    parser.add_argument("--timeout", type=int, default=120, help="seconds per run")
    args = parser.parse_args()

    root = workspace()
    rf = runfiles.Create()
    home = rf.Rlocation(HOME_RUNFILES)
    if not home or not os.path.isfile(os.path.join(home, "lib", "use-gui.jar")):
        sys.exit("model_status: the USE home is not in the runfiles")
    java = java_path(rf)
    out = os.path.abspath(args.out)
    os.makedirs(out, exist_ok=True)
    previous_tsv = read_text(args.previous or os.path.join(out, "latest.tsv"))
    heading = args.heading or default_heading(root)
    models = list_models(root, args.limit)

    started = time.monotonic()
    rows = []
    with concurrent.futures.ThreadPoolExecutor(max_workers=args.workers) as pool:
        for model_rows in pool.map(lambda m: judge_model(java, home, root, m, args.timeout), models):
            rows.extend(model_rows)
    current_tsv = render_tsv(rows)
    entry = history.history_entry(previous_tsv, current_tsv, heading)

    old_history = read_text(os.path.join(out, "history.md"))
    separator = "" if not old_history else ("\n" if old_history.endswith("\n") else "\n\n")
    with open(os.path.join(out, "history.md"), "w", encoding="utf-8") as f:
        f.write(old_history + separator + entry)
    with open(os.path.join(out, "latest.tsv"), "w", encoding="utf-8") as f:
        f.write(current_tsv)
    print(f"model_status: {len(models)} models, {len(rows)} runs, {time.monotonic() - started:.0f}s, written to {out}")


if __name__ == "__main__":
    main()
