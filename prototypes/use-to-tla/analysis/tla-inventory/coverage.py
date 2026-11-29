"""Score USE against TLA+ and PlusCal from the inventory.

Usage: python3 -I coverage.py [tla-inventory.tsv] [extract.tsv]

Prints the count of rows per use_today and per target_form, and the score: native or translated
counts 1, annotation 0.5, none 0, out of the rows whose target_form is not out-of-scope. Exits 1
if a cell has an unknown value, a native or translated cell cites no file and line, or the
constructs differ from those extract.py wrote.
"""

import collections
import csv
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
USE_TODAY = {"native": 1.0, "translated": 1.0, "annotation": 0.5, "none": 0.0}
TARGETS = ("ocl", "native-extension", "annotation", "out-of-scope")
CITATION = re.compile(r"\w+\.(gpart|java):\d+")


def read(path):
	with open(path, encoding="utf-8", newline="") as f:
		return list(csv.DictReader(f, delimiter="\t", quoting=csv.QUOTE_NONE))


def main(inventory, extract):
	rows, errors = read(inventory), []
	for r in rows:
		level = r["use_today"].split()[0].rstrip(";")
		target = r["target_form"].split(":")[0]
		if level not in USE_TODAY:
			errors.append("%s: use_today starts with %r" % (r["construct"], level))
		if target not in TARGETS:
			errors.append("%s: target_form is %r" % (r["construct"], target))
		if level in ("native", "translated") and not CITATION.search(r["use_today"]):
			errors.append("%s: %s with no file and line" % (r["construct"], level))
		r["level"], r["target"] = level, target
	if os.path.exists(extract):
		jar = {e["construct"] for e in read(extract) if e["construct"]}
		ours = {r["construct"] for r in rows}
		errors += ["in the jar extract, not in the inventory: " + c for c in sorted(jar - ours)]
		errors += ["in the inventory, not in the jar extract: " + c for c in sorted(ours - jar)]
	if errors:
		sys.exit("\n".join(errors))
	print("rows: %d" % len(rows))
	for column in ("level", "target"):
		counts = collections.Counter(r[column] for r in rows)
		print(("use_today" if column == "level" else "target_form") + ": "
			+ ", ".join("%s %d" % (k, counts[k]) for k in (USE_TODAY if column == "level" else TARGETS)))
	scope = [r for r in rows if r["target"] != "out-of-scope"]
	score = sum(USE_TODAY[r["level"]] for r in scope)
	print("score against TLA+ and PlusCal: %.1f of %d in-scope constructs (%.0f%%)" % (score, len(scope),
		100 * score / len(scope)))
	for category in sorted({r["category"] for r in scope}):
		part = [r for r in scope if r["category"] == category]
		print("  %-14s %4.1f of %d" % (category, sum(USE_TODAY[r["level"]] for r in part), len(part)))


if __name__ == "__main__":
	args = sys.argv[1:]
	main(args[0] if args else os.path.join(HERE, "tla-inventory.tsv"),
		args[1] if len(args) > 1 else os.path.join(HERE, "extract.tsv"))
