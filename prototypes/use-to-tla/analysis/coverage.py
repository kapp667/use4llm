"""Check coverage.tsv and print the TLA+ coverage score.

Usage: python3 -I coverage.py
Exit status 1 if an evidence path is missing, a `yes` has no evidence,
a `partial` has no missing note, a status is not yes, partial or no,
or the table does not have 14 rows.
"""
import csv
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]  # analysis -> use-to-tla -> prototypes -> repository root
COLUMNS = ["written_in_use", "generated_in_tla", "checked_by_tlc", "judged_by_independent_probe"]
WEIGHT = {"yes": 1.0, "partial": 0.5, "no": 0.0}
NOTIONS = 14


def main():
    with open(HERE / "coverage.tsv", newline="", encoding="utf-8") as f:
        rows = list(csv.DictReader(f, delimiter="\t"))
    errors = []
    if len(rows) != NOTIONS:
        errors.append(f"expected {NOTIONS} rows, found {len(rows)}")
    counts = {c: {s: 0 for s in WEIGHT} for c in COLUMNS}
    for row in rows:
        paths = [p for p in row["evidence"].split(";") if p]
        for p in paths:
            if not (ROOT / p).exists():
                errors.append(f"{row['notion']}: evidence path not found: {p}")
        marks = []
        for c in COLUMNS:
            s = row[c]
            if s not in WEIGHT:
                errors.append(f"{row['notion']}: bad status {s!r} in {c}")
                continue
            counts[c][s] += 1
            marks.append(s)
            if s == "yes" and not paths:
                errors.append(f"{row['notion']}: {c} is yes without evidence")
            if s == "partial" and not row["missing"].strip():
                errors.append(f"{row['notion']}: {c} is partial without a missing note")
        score = sum(WEIGHT[m] for m in marks)
        print(f"{row['notion']:<40} {' '.join(f'{m:<7}' for m in marks)} {score:.1f}/4")
    total = 0.0
    for c in COLUMNS:
        n = counts[c]
        total += sum(WEIGHT[s] * n[s] for s in WEIGHT)
        print(f"{c:<30} yes={n['yes']} partial={n['partial']} no={n['no']}")
    print(f"score {total:.1f}/{NOTIONS * len(COLUMNS)}")
    for e in errors:
        print("ERROR:", e, file=sys.stderr)
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
