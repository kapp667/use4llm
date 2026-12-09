"""Score USE against TLA+ and PlusCal from the inventory.

Usage: python3 -I coverage.py [tla-inventory.tsv] [extract.tsv]

Prints, over the rows whose target_form is not out-of-scope, two sides and the rows complete on
both. The TLA+ side holds when the construct is written in the model and tla_today is generated. A
tlc row written as an annotation counts as written, and annotation-generated counts as generated,
because only TLC judges it and the annotation is all USE has to carry. The USE checker side holds
when use_evaluates is yes, and is needed only for judge use or both. Exits 1 if a cell has an
unknown value, a native or translated cell cites no file and line, judge and use_evaluates
disagree, or the constructs differ from those extract.py wrote. The two old scores (I2) print last,
superseded.
"""

import collections
import csv
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
USE_TODAY = {"native": 1.0, "translated": 1.0, "annotation": 0.5, "none": 0.0}
TLA_TODAY = {"generated": 1.0, "annotation-generated": 0.5, "refused": 0.0, "no-form": 0.0}
JUDGE = ("use", "tlc", "both")
EVALUATES = ("yes", "no", "n/a")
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
		if target != "out-of-scope":
			if r["judge"] not in JUDGE:
				errors.append("%s: judge is %r" % (r["construct"], r["judge"]))
			if r["use_evaluates"] not in EVALUATES:
				errors.append("%s: use_evaluates is %r" % (r["construct"], r["use_evaluates"]))
			if (r["judge"] == "tlc") != (r["use_evaluates"] == "n/a"):
				errors.append("%s: judge %s with use_evaluates %s" % (r["construct"], r["judge"], r["use_evaluates"]))
			if r["use_evaluates"] == "yes" and not r["use_eval_evidence"]:
				errors.append("%s: use_evaluates yes with no evidence" % r["construct"])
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
	for r in scope:
		tlc = r["judge"] == "tlc"
		written = r["level"] in ("native", "translated") or (r["level"] == "annotation" and tlc)
		generated = r["tla_today"] == "generated" or (r["tla_today"] == "annotation-generated" and tlc)
		r["tla_side"] = written and generated
		r["needs_use"] = r["judge"] in ("use", "both")
		r["use_side"] = (not r["needs_use"]) or r["use_evaluates"] == "yes"
		r["complete"] = r["tla_side"] and r["use_side"]
	print("rows by judge: " + ", ".join("%s %d" % (j, sum(r["judge"] == j for r in scope)) for j in JUDGE))
	tla = sum(r["tla_side"] for r in scope)
	need = [r for r in scope if r["needs_use"]]
	use = sum(r["use_evaluates"] == "yes" for r in need)
	done = sum(r["complete"] for r in scope)
	print("TLA+ side, written in the model and generated: %d of %d in-scope constructs" % (tla, len(scope)))
	print("USE checker side, USE evaluates (judge use or both): %d of %d constructs" % (use, len(need)))
	print("complete, both sides it needs hold: %d of %d in-scope constructs (%.0f%%)" % (done, len(scope), 100 * done / len(scope)))
	for category in sorted({r["category"] for r in scope}):
		part = [r for r in scope if r["category"] == category]
		print("  %-14s %2d of %d" % (category, sum(r["complete"] for r in part), len(part)))
	print("missing the TLA+ side:")
	for r in scope:
		if not r["tla_side"]:
			print("  %-34s judge %-4s use_today %-10s tla_today %s" % (r["construct"], r["judge"], r["level"], r["tla_today"]))
	print("missing the USE checker side (judge use or both, USE does not evaluate):")
	for r in need:
		if r["use_evaluates"] != "yes":
			print("  %-34s judge %-4s %s" % (r["construct"], r["judge"], r["use_eval_evidence"]))
	print("superseded, I2 scores (kept for comparison):")
	for label, column, table in (("what reaches TLA+ today (tla_today)", "tla_today", TLA_TODAY),
			("what USE can write (use_today)", "level", USE_TODAY)):
		score = sum(table[r[column]] for r in scope)
		print("  %s: %.1f of %d" % (label, score, len(scope)))


if __name__ == "__main__":
	args = sys.argv[1:]
	main(args[0] if args else os.path.join(HERE, "tla-inventory.tsv"),
		args[1] if len(args) > 1 else os.path.join(HERE, "extract.tsv"))
