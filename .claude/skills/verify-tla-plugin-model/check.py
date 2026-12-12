#!/usr/bin/env python3
"""Run the formal checks of the TLA+ plugin's self-model through the real USE shell.

usage: check.py <USE home> <ModelValidator jar> <evidence dir> [--model <model file>]

Every check is one row of cases.tsv: a model (the committed one, or a mutant of it from
mutants.tsv), a command file under cmds/, and the lines the transcript must and must not hold.
A row passes when every `require` pattern matches, no `forbid` pattern and no common forbid
pattern matches, and USE exited. Exit status: 0 when every row passes, 1 otherwise, 2 on bad input.
"""

import argparse
import csv
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
COMMON_FORBID = [r"^\[?Error", r"Exception", r"N/A"]
TIMEOUT_SECONDS = 180


def read_table(path):
    with open(path, newline="", encoding="utf-8") as handle:
        return list(csv.DictReader(handle, delimiter="\t", quoting=csv.QUOTE_NONE))


def patterns(cell):
    return [p for p in (cell or "").split(";;") if p]


def private_home(use_home, mv_jar, dest):
    """A USE home whose lib/plugins holds only the ModelValidator jar; the rest is symlinked."""
    (dest / "lib" / "plugins").mkdir(parents=True)
    for entry in use_home.iterdir():
        if entry.name != "lib":
            (dest / entry.name).symlink_to(entry)
    for entry in (use_home / "lib").iterdir():
        if entry.name != "plugins":
            (dest / "lib" / entry.name).symlink_to(entry)
    shutil.copy(mv_jar, dest / "lib" / "plugins" / mv_jar.name)


def mutate(text, mutant, mutants):
    """Apply a mutant of mutants.tsv. In `old` and `new`, the two characters \\n stand for a line break."""
    rows = [m for m in mutants if m["mutant"] == mutant]
    if len(rows) != 1:
        sys.exit(f"check: mutant {mutant!r} is not defined once in mutants.tsv")
    old, new = (rows[0][key].replace("\\n", "\n") for key in ("old", "new"))
    if text.count(old) != 1:
        sys.exit(
            f"check: mutant {mutant!r}: the text to replace occurs {text.count(old)} times, expected 1"
        )
    return text.replace(old, new)


def variant(text, spec, mutants):
    """The model of a case: `real`, a mutant, or mutants joined by `+`, applied from left to right."""
    for mutant in spec.split("+"):
        if mutant != "real":
            text = mutate(text, mutant, mutants)
    return text


def run_case(case, home, model_text, mutants, evidence):
    out = evidence / case["case"]
    out.mkdir(parents=True)
    text = variant(model_text, case["model"], mutants)
    run = out / "run"
    shutil.copytree(HERE / "cmds", run)
    (run / "tla-plugin.use").write_text(text, encoding="utf-8")
    cmd = [
        "java",
        "-Djava.awt.headless=true",
        f"-Djava.util.prefs.userRoot={home.parent}",
        f"-Djava.io.tmpdir={home.parent}",
        "-jar",
        str(home / "lib" / "use-gui.jar"),
        f"-H={home}",
        "-nogui",
        "-nr",
        "tla-plugin.use",
        case["cmds"],
    ]
    try:
        done = subprocess.run(
            cmd,
            cwd=run,
            stdin=subprocess.DEVNULL,
            capture_output=True,
            text=True,
            timeout=TIMEOUT_SECONDS,
            check=False,
        )
        raw, status = done.stdout + done.stderr, done.returncode
    except subprocess.TimeoutExpired:
        raw, status = "timeout", 124
    lines = [ln for ln in raw.splitlines() if not ln.startswith("Picked up ")]
    (out / "transcript.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")
    problems = [] if status == 0 else [f"USE exit status {status}"]
    problems += [
        f"missing: {p}"
        for p in patterns(case["require"])
        if not any(re.search(p, ln) for ln in lines)
    ]
    problems += [
        f"forbidden: {p}"
        for p in COMMON_FORBID + patterns(case["forbid"])
        if any(re.search(p, ln) for ln in lines)
    ]
    (out / "verdict").write_text(
        "PASS\n" if not problems else "FAIL\n" + "\n".join(problems) + "\n"
    )
    return problems


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("use_home")
    ap.add_argument("mv_jar")
    ap.add_argument("evidence")
    ap.add_argument(
        "--model", default=str(ROOT / "plugins" / "TlaPlugin" / "model" / "tla-plugin.use")
    )
    args = ap.parse_args()
    use_home, mv_jar, evidence = (
        Path(args.use_home).resolve(),
        Path(args.mv_jar).resolve(),
        Path(args.evidence),
    )
    if not (use_home / "lib" / "use-gui.jar").is_file() or not mv_jar.is_file():
        sys.exit("check: need <USE home>/lib/use-gui.jar and the ModelValidator jar")
    if evidence.exists() and any(evidence.iterdir()):
        sys.exit(
            "check: the evidence folder is not empty; evidence is never overwritten"
        )
    cases, mutants = read_table(HERE / "cases.tsv"), read_table(HERE / "mutants.tsv")
    model_text = Path(args.model).read_text(encoding="utf-8")
    failed = 0
    with tempfile.TemporaryDirectory() as scratch:
        home = Path(scratch) / "home"
        private_home(use_home, mv_jar, home)
        for case in cases:
            problems = run_case(case, home, model_text, mutants, evidence)
            print(("FAIL " if problems else "PASS ") + case["case"])
            for problem in problems:
                print("  " + problem)
            failed += bool(problems)
    print(f"model-check: {len(cases) - failed} of {len(cases)} cases passed")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    os.umask(0o022)
    main()
