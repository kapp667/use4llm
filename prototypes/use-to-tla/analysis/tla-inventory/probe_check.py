"""Check tla-inventory.tsv against the runs of probe.sh.

Usage: python3 -I probe_check.py <out dir> <tla-inventory.tsv> <probes dir>

For each row with a tla_probe "<probe>:<operation>", the operation's status in <out>/gen/<probe>/ops.tsv
must be translated when tla_today is generated or annotation-generated, and refused when it is refused,
and SANY and TLC must parse the spec. For "noform:<name>", USE or tlaops must have rejected the model.
Writes <out>/results.tsv and exits 1 on any disagreement.
"""

import csv
import os
import sys

REJECTED = ("mismatched input", "missing '", "no viable alternative", "unknown key", "Could not compile",
	"extraneous input", "token recognition error", "does not compile")


def table(path):
	with open(path, encoding="utf-8", newline="") as f:
		return list(csv.DictReader(f, delimiter="\t", quoting=csv.QUOTE_NONE))


def read(path):
	try:
		with open(path, encoding="utf-8", errors="replace") as f:
			return f.read()
	except OSError:
		return ""


def main(out, inventory, probes):
	errors, results, parsed = [], [], {}
	for r in table(inventory):
		probe = r["tla_probe"]
		if probe == "-":
			results.append((r["construct"], r["tla_today"], probe, "no probe", ""))
			continue
		name, op = probe.split(":", 1)
		if name == "noform":
			text = read(os.path.join(out, "work", "noform", op + ".txt"))
			hit = next((m for m in REJECTED if m in text), None)
			if r["tla_today"] != "no-form" or not hit:
				errors.append("%s: no-form claim, %s rejected by: %s" % (r["construct"], op, hit))
			results.append((r["construct"], r["tla_today"], probe, "rejected", hit or ""))
			continue
		ops = parsed.setdefault(name, table(os.path.join(out, "gen", name, "ops.tsv"))
			if os.path.exists(os.path.join(out, "gen", name, "ops.tsv")) else [])
		hits = [o for o in ops if o["kind"] in ("operation", "step", "fairness", "property", "invariant", "constant", "assume")
			and (o["name"].endswith("::" + op) or o["name"] == op or o["name"].endswith(" " + op))]
		got = {o["status"] for o in hits}
		want = "refused" if r["tla_today"] == "refused" else "translated"
		if got != {want}:
			errors.append("%s: probe %s expects %s, ops.tsv has %s" % (r["construct"], probe, want, sorted(got)))
		detail = next((o["detail"] for o in hits if o["status"] == "refused"), "")
		if want == "translated":
			sany, tlc = read(os.path.join(out, "gen", name, "sany.txt")), read(os.path.join(out, "gen", name, "tlc.txt"))
			if "error" in sany.lower() or "Fatal" in sany or "Parsing file" not in tlc or "Semantic error" in tlc:
				errors.append("%s: SANY or TLC does not parse gen/%s/UseOps.tla" % (r["construct"], name))
		results.append((r["construct"], r["tla_today"], probe, ",".join(sorted(got)), detail))
	with open(os.path.join(out, "results.tsv"), "w", encoding="utf-8", newline="\n") as f:
		f.write("construct\ttla_today\ttla_probe\trun_status\trefusal\n")
		for row in results:
			f.write("\t".join(row) + "\n")
	if errors:
		sys.exit("\n".join(errors))
	print("probe_check: %d rows agree with the runs" % len(results))


if __name__ == "__main__":
	main(*sys.argv[1:4])
