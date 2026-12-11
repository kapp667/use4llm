#!/usr/bin/env python3
"""Check that every CI action outside Maven has a row in ci/outside-maven.tsv.

An action outside Maven is one of these:
- a `run` step of .github/workflows/*.yml whose first command is not `./mvnw` or `mvn`;
- a `uses` step whose action is not in ALLOWED_ACTIONS;
- a `step_ok <name>` step of a script in SCRIPTS, which Maven calls but whose steps it cannot see.

Each row of ci/outside-maven.tsv names one action by `file`, `job` and `step`, with its input,
its reason to stay out of Maven and its marginal cost under Maven. A script step has `-` as its job.

Fails when an action has no row, when a row names no step, when a run step has no name, and when
the workflows hold no action at all. Prints one line per error and exits 1 on any error, 2 on a
missing input.

Usage: ci/check-outside-maven.py
"""

import re
import sys
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parent.parent
LIST = Path("ci/outside-maven.tsv")
WORKFLOWS = Path(".github/workflows")
SCRIPTS = (Path("plugins/TlaPlugin/gate.sh"),)
HEADER = ["file", "job", "step", "input", "reason", "cost"]
MAVEN = ("./mvnw", "mvn")
ALLOWED_ACTIONS = {
    "actions/checkout",
    "actions/setup-java",
    "actions/setup-python",
    "actions/cache",
    "actions/upload-artifact",
    "actions/download-artifact",
}
SCRIPT_STEP = re.compile(r"^\s*step_ok ([A-Za-z0-9_-]+)\s*$")


def first_command(run):
    """Return the first word of the first line of a run block that is not blank or a comment."""
    for line in run.splitlines():
        line = line.strip()
        if line and not line.startswith("#"):
            return line.split()[0]
    return ""


def actions(errors):
    """Return the set of (file, job, step) of every step, and the set of those outside Maven."""
    every, outside = set(), set()
    for path in sorted((ROOT / WORKFLOWS).glob("*.yml")):
        file = str(path.relative_to(ROOT))
        for job, body in (yaml.safe_load(path.read_text(encoding="utf-8")).get("jobs") or {}).items():
            for step in body.get("steps") or []:
                name = step.get("name") or step.get("uses", "")
                key = (file, job, name)
                every.add(key)
                if "run" in step:
                    if not step.get("name"):
                        errors.append(f"{file}: job {job}: a run step has no name, so no row can list it")
                    elif first_command(step["run"]) not in MAVEN:
                        outside.add(key)
                elif step.get("uses", "").split("@")[0] not in ALLOWED_ACTIONS:
                    outside.add(key)
    for script in SCRIPTS:
        for line in (ROOT / script).read_text(encoding="utf-8").splitlines():
            match = SCRIPT_STEP.match(line)
            if match:
                key = (str(script), "-", match.group(1))
                every.add(key)
                outside.add(key)
    return every, outside


def main():
    missing = [p for p in (LIST, WORKFLOWS, *SCRIPTS) if not (ROOT / p).exists()]
    if missing:
        print(f"missing input: {', '.join(map(str, missing))}", file=sys.stderr)
        return 2
    errors = []
    lines = (ROOT / LIST).read_text(encoding="utf-8").splitlines()
    if not lines or lines[0].split("\t") != HEADER:
        print(f"{LIST}:1: the header must be {' '.join(HEADER)}, tab-separated", file=sys.stderr)
        return 1
    rows = {}
    for number, line in enumerate(lines[1:], start=2):
        fields = line.split("\t")
        if len(fields) != len(HEADER) or not all(fields):
            errors.append(f"{LIST}:{number}: a row needs {len(HEADER)} non-empty tab-separated fields")
            continue
        key = tuple(fields[:3])
        if key in rows:
            errors.append(f"{LIST}:{number}: duplicate of line {rows[key]}")
        rows.setdefault(key, number)
    every, outside = actions(errors)
    if not outside:
        errors.append(f"{WORKFLOWS}: no action outside Maven found, so the check verified nothing")
    for file, job, step in sorted(outside - rows.keys()):
        errors.append(f"{file}: job {job}, step {step}: runs outside Maven and has no row in {LIST}")
    for key in sorted(rows.keys() - every):
        file, job, step = key
        errors.append(f"{LIST}:{rows[key]}: {file}, job {job}, step {step}: names no step")
    for error in errors:
        print(error, file=sys.stderr)
    if errors:
        return 1
    print(f"outside-maven: {len(outside)} actions outside Maven, each with a row in {LIST}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
