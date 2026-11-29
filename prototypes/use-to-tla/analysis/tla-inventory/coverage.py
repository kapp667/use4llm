"""Score USE against TLA+ and PlusCal from the inventory.

Usage: python3 -I coverage.py [tla-inventory.tsv] [extract.tsv]

Prints two scores over the rows whose target_form is not out-of-scope. The first is what reaches
TLA+ today, from tla_today (settled by probe.sh): generated 1, annotation-generated 0.5, refused
or no-form 0. The second is what USE can write, from use_today: native or translated 1,
annotation 0.5, none 0. Exits 1 if a cell has an unknown value, a native or translated cell cites
no file and line, or the constructs differ from those extract.py wrote.
"""

import collections
import csv
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
USE_TODAY = {"native": 1.0, "translated": 1.0, "annotation": 0.5, "none": 0.0}
TLA_TODAY = {"generated": 1.0, "annotation-generated": 0.5, "refused": 0.0, "no-form": 0.0}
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
		if r["tla_today"] not in TLA_TODAY:
			errors.append("%s: tla_today is %r" % (r["construct"], r["tla_today"]))
		if r["tla_today"] != "no-form" and r["tla_probe"] == "-":
			errors.append("%s: tla_today %s with no probe" % (r["construct"], r["tla_today"]))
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
	for column, name, values in (("level", "use_today", USE_TODAY), ("target", "target_form", TARGETS),
			("tla_today", "tla_today", TLA_TODAY)):
		counts = collections.Counter(r[column] for r in rows)
		print(name + ": " + ", ".join("%s %d" % (k, counts[k]) for k in values))
	scope = [r for r in rows if r["target"] != "out-of-scope"]
	for label, column, table in (("score, what reaches TLA+ today (tla_today)", "tla_today", TLA_TODAY),
			("score, what USE can write, not what reaches TLA+ (use_today)", "level", USE_TODAY)):
		score = sum(table[r[column]] for r in scope)
		print("%s: %.1f of %d in-scope constructs (%.0f%%)" % (label, score, len(scope), 100 * score / len(scope)))
		for category in sorted({r["category"] for r in scope}):
			part = [r for r in scope if r["category"] == category]
			print("  %-14s %4.1f of %d" % (category, sum(table[r[column]] for r in part), len(part)))
	print("rows where a run changed the use_today verdict:")
	for r in scope:
		before, after = USE_TODAY[r["level"]], TLA_TODAY[r["tla_today"]]
		if before != after:
			print("  %-34s use_today %-10s tla_today %-20s %s" % (r["construct"], r["level"], r["tla_today"], r["tla_probe"]))


if __name__ == "__main__":
	args = sys.argv[1:]
	main(args[0] if args else os.path.join(HERE, "tla-inventory.tsv"),
		args[1] if len(args) > 1 else os.path.join(HERE, "extract.tsv"))
