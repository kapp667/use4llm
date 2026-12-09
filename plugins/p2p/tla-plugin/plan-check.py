#!/usr/bin/env python3
"""Check that every handover claim belongs to exactly one unit of the plan.

Usage: plan-check.py [plan.md] [handover dir]

Reads the unit table of the plan (the table whose header has the cells
"Unit" and "Claims"), the "New claim" table, the "Dropped claim" table and the
claim ids of claims-a.tsv and claims-b.tsv. Exits 1 when a claim id is missing
from the plan, sits in two places, is not a known claim, or sits in a row that
names no unit. Exits 0 and prints one summary line otherwise.
"""

import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
CLAIM_ID = re.compile(r"\b[abn]-\d+\b")


def tables(text):
    """Yield (header cells, data rows as cell lists) for each Markdown table."""
    block = []
    for line in text.splitlines() + [""]:
        if line.lstrip().startswith("|"):
            block.append([c.strip() for c in line.strip().strip("|").split("|")])
            continue
        if len(block) >= 2:
            yield block[0], block[2:]
        block = []


def column(header, name):
    return header.index(name) if name in header else None


def main():
    plan = Path(sys.argv[1]) if len(sys.argv) > 1 else HERE / "plan.md"
    handover = Path(sys.argv[2]) if len(sys.argv) > 2 else HERE / "handover"
    known = []
    for name in ("claims-a.tsv", "claims-b.tsv"):
        lines = (handover / name).read_text(encoding="utf-8").splitlines()[1:]
        known += [line.split("\t")[0] for line in lines if line.strip()]

    errors = []
    new_ids, placed, units = [], {}, 0
    for header, rows in tables(plan.read_text(encoding="utf-8")):
        unit_col, claims_col = column(header, "Unit"), column(header, "Claims")
        new_col, drop_col = column(header, "New claim"), column(header, "Dropped claim")
        for n, row in enumerate(rows, 1):
            if new_col is not None:
                new_ids += [i for i in CLAIM_ID.findall(row[new_col]) if i.startswith("n-")]
            elif drop_col is not None:
                if len(row) < 2 or not row[1]:
                    errors.append(f"dropped claim row {n} gives no reason")
                for i in CLAIM_ID.findall(row[drop_col]):
                    placed.setdefault(i, []).append("dropped")
            elif unit_col is not None and claims_col is not None:
                units += 1
                ids = CLAIM_ID.findall(row[claims_col])
                if not row[unit_col]:
                    errors.append(f"unit table row {n} names no unit: {', '.join(ids)}")
                for i in ids:
                    placed.setdefault(i, []).append(row[unit_col] or f"row {n}")

    if units == 0:
        errors.append(f"{plan}: no table with the cells 'Unit' and 'Claims'")
    expected = known + new_ids
    for i in expected:
        if i not in placed:
            errors.append(f"{i}: missing from the plan")
    for i, where in placed.items():
        if i not in expected:
            errors.append(f"{i}: not a claim of claims-a.tsv, claims-b.tsv or the New claim table")
        if len(where) > 1:
            errors.append(f"{i}: in {len(where)} places: {', '.join(where)}")

    for e in errors:
        print(f"FAIL {e}")
    if errors:
        return 1
    dropped = sum(1 for w in placed.values() if w == ["dropped"])
    print(f"OK {len(expected)} claims ({len(known)} handover, {len(new_ids)} new) "
          f"in {units} units, {dropped} dropped")
    return 0


if __name__ == "__main__":
    sys.exit(main())
