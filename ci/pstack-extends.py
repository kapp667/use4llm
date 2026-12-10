#!/usr/bin/env python3
"""Check that every file of the use-mode skill names the pstack files it extends.

The first line of each .md file under .claude/skills/use-mode/, after the
frontmatter, must read `Extends pstack <path>[, <path>...].`, with each path
relative to the pstack root. Each named path must appear in the committed
manifest .claude/skills/use-mode/reference/pstack-files.txt.

Usage:
  ci/pstack-extends.py                         check the first lines against the manifest
  ci/pstack-extends.py --pstack <root>         also check that each manifest path exists
  ci/pstack-extends.py --write-manifest <root> rewrite the manifest from the named paths

Prints one line per error, `<file>:<line>: <message>`, and exits 1 on any error.
"""

import argparse
import textwrap
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SKILL = Path(".claude/skills/use-mode")
MANIFEST = SKILL / "reference" / "pstack-files.txt"
PATH = r"[A-Za-z0-9_-]+(?:/[A-Za-z0-9_.-]+)*\.md"
LINE = re.compile(rf"^Extends pstack ({PATH}(?:, {PATH})*)\.$")


def first_line(lines):
    """Return the index of the first non-blank line after the frontmatter, or None."""
    i = 0
    if lines and lines[0] == "---":
        i = next((k + 1 for k in range(1, len(lines)) if lines[k] == "---"), len(lines))
    while i < len(lines) and not lines[i].strip():
        i += 1
    return i if i < len(lines) else None


def named_paths(errors):
    """Map each pstack path to the (file, line) places that name it."""
    names = {}
    for md in sorted((ROOT / SKILL).rglob("*.md")):
        rel = md.relative_to(ROOT)
        lines = md.read_text(encoding="utf-8").splitlines()
        i = first_line(lines)
        m = LINE.match(lines[i]) if i is not None else None
        if not m:
            errors.append(f"{rel}:{(i or 0) + 1}: first line must read 'Extends pstack <path>[, <path>...].'")
            continue
        for p in m.group(1).split(", "):
            names.setdefault(p, []).append((rel, i + 1))
    return names


def read_manifest():
    path = ROOT / MANIFEST
    if not path.is_file():
        return []
    rows = path.read_text(encoding="utf-8").splitlines()
    return [(n, r.strip()) for n, r in enumerate(rows, 1) if r.strip() and not r.startswith("#")]


def main():
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--pstack", type=Path, help="pstack root: each manifest path must exist under it")
    ap.add_argument("--write-manifest", type=Path, metavar="ROOT", help="rewrite the manifest, then check against ROOT")
    args = ap.parse_args()
    errors = []
    names = named_paths(errors)
    if args.write_manifest:
        body = "# pstack files that use-mode extends. Regenerate: ci/pstack-extends.py --write-manifest <pstack root>\n"
        (ROOT / MANIFEST).write_text(body + "".join(f"{p}\n" for p in sorted(names)), encoding="utf-8")
        args.pstack = args.write_manifest
    manifest = read_manifest()
    listed = {p for _, p in manifest}
    for p, places in sorted(names.items()):
        if p not in listed:
            for rel, n in places:
                errors.append(f"{rel}:{n}: {p} is not in {MANIFEST}")
    if args.pstack:
        for n, p in manifest:
            if not (args.pstack / p).is_file():
                errors.append(f"{MANIFEST}:{n}: {p} does not exist under the pstack root")
    for e in errors:
        print(e)
    if errors:
        return 1
    print(f"pstack-extends: {len(names)} pstack files named, all in the manifest" + (", all present" if args.pstack else ""))
    return 0


if __name__ == "__main__":
    sys.exit(main())
