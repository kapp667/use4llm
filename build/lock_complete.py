"""Checks that every lock file holds the coordinates that the build requests (spec C12).

Hand-written. `//build:lock_complete_test` runs it with the path of build/generated/expected.json,
which lists each resolution and its requested coordinates `g:a:v`. For each resolution the test
reads build/<name>_install.json and prints:

    MISSING <g:a:v>: absent from the lock
    <lock path>: no https repository lists

and exits 1 when it prints any line. It exits 0 otherwise.
"""

import json
import os
import sys


def check(expected_path):
    with open(expected_path, encoding="utf-8") as f:
        expected = json.load(f)
    base = os.path.dirname(os.path.dirname(expected_path))
    findings = []
    for name, res in sorted(expected["resolutions"].items()):
        lock_path = os.path.join(base, name + "_install.json")
        with open(lock_path, encoding="utf-8") as f:
            lock = json.load(f)
        repos = lock.get("repositories", {})
        urls = list(repos) if isinstance(repos, dict) else [r.get("url", "") for r in repos]
        if not any(u.startswith("https://") for u in urls):
            findings.append(f"{lock_path}: no https repository lists")
        artifacts = lock.get("artifacts", {})
        for coord in res["requested"]:
            parts = coord.split(":")
            ga, version = f"{parts[0]}:{parts[1]}", parts[-1]
            entry = artifacts.get(ga)
            if entry is None or entry.get("version") != version:
                findings.append(f"MISSING {coord}: absent from the lock")
    return findings


def main(argv):
    if len(argv) != 1:
        print("usage: lock_complete.py build/generated/expected.json", file=sys.stderr)
        return 2
    findings = check(argv[0])
    for line in findings:
        print(line)
    return 1 if findings else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
