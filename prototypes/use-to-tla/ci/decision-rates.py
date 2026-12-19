#!/usr/bin/env python3
"""Report the owner reversal rate of each decision class in the TLA+ protocol log.

Usage: python3 -I decision-rates.py [log]   (default: ../tla-protocol-log.tsv from this file)

The log has 8 tab-separated fields per line; `class` is the 7th and `reversed_by_owner` the 8th.
For each class D1 to D4, prints the rows, the reversed rows (non-empty `reversed_by_owner`) and
the rate. Exits 1 on a line without 8 fields, or with `RAISE PROOF BAR: Dn` when a class has two
or more reversals among its last ten rows. Section 7 of use-mode's `decide.md` says what to do then.
"""
import os, sys

CLASSES = ("D1", "D2", "D3", "D4")
FIELDS = 8
WINDOW, LIMIT = 10, 2

path = sys.argv[1] if len(sys.argv) > 1 else os.path.join(
    os.path.dirname(os.path.abspath(__file__)), "..", "tla-protocol-log.tsv")
with open(path, encoding="utf-8", newline="") as f:
    lines = f.read().split("\n")
if lines and lines[-1] == "":
    lines.pop()

reversed_by_class = {c: [] for c in CLASSES}  # one bool per row of the class, in log order
bad = False
for n, line in enumerate(lines, 1):
    cells = line.rstrip("\r").split("\t")
    if len(cells) != FIELDS:
        print(f"line {n}: {len(cells)} fields, expected {FIELDS}")
        bad = True
        continue
    if n > 1 and cells[6].strip() in reversed_by_class:
        reversed_by_class[cells[6].strip()].append(cells[7].strip() != "")
if bad:
    sys.exit(1)

raise_bar = []
for c, rows in reversed_by_class.items():
    rev = sum(rows)
    rate = f"{rev / len(rows):.2f}" if rows else "-"
    print(f"{c}\trows {len(rows)}\treversed {rev}\trate {rate}")
    if sum(rows[-WINDOW:]) >= LIMIT:
        raise_bar.append(c)
for c in raise_bar:
    print(f"RAISE PROOF BAR: {c}")
sys.exit(1 if raise_bar else 0)
