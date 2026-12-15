"""Check the gap inventory of the proof chain and write docs/proof-chain/chain-gaps.md.

Usage: python3 -I chain_gaps.py [--check]

Reads docs/proof-chain/chain-gaps.tsv (one row per element, one status per tool) and
docs/proof-chain/chain-gap-items.tsv (one gap per `missing` cell, one probe per `unknown` cell),
from the repository root, wherever the script is run from.
With --check, it only validates and writes nothing.

Exit status 1 when:
- a status is not ok, partial, missing, unknown or na;
- an evidence token does not hold (see check_evidence);
- a `missing` cell has no gap, or an `unknown` cell has no probe;
- an item points at a cell that is not `missing` (gap) or `unknown` (probe);
- an item depends on an id that does not exist, or names an unknown stage;
- a row with ok in both tla and filmstrip has no `best` text.
"""
import csv
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]  # scripts -> skill -> skills -> .claude -> repository root
DATA = ROOT / "docs/proof-chain"
REFUSALS = ROOT / "plugins/TlaPlugin/src/main/java/org/tzi/use/tla/api/RefusalCode.java"

TOOLS = ["usecore", "checker", "tla", "mv", "filmstrip"]
TOOL_NAMES = {
	"usecore": "useCore",
	"checker": "USE checker",
	"tla": "TLA+ plugin",
	"mv": "ModelValidator",
	"filmstrip": "Filmstrip",
}
ICONS = {"ok": "🟢", "partial": "🟡", "missing": "🔴", "na": "➖", "unknown": "❔"}
CORE_KINDS = {"grammar", "evaluator", "checker"}
KIND_NAMES = {
	"plugin": "TLA+ plugin",
	"grammar": "useCore grammar",
	"evaluator": "useCore evaluator",
	"checker": "useCore checker",
	"filmstrip": "Filmstrip",
	"decision": "decision",
	"probe": "probe",
}
STEPS = {
	"0": "Stage 0: finish the TLA+ plugin",
	"1": "Stage 1: cover plain UML",
	"2": "Stage 2: make the verdicts explicit",
	"3": "Stage 3: derive scenarios in the model",
	"4": "Stage 4: extend the chain to the code",
	"5": "Stage 5: check inductiveness with Filmstrip",
	"6": "Stage 6: prove state systems without bounds with TLAPS",
	"7": "Stage 7: prove pure functions with Lean",
	"8": "Stage 8: generalize the loop",
}


def read(name):
	with open(DATA / name, newline="", encoding="utf-8") as f:
		return list(csv.DictReader(f, delimiter="\t"))


def check_evidence(token, refusal_text):
	"""Return an error message, or None when the token holds.

	path            the file or folder exists
	path:LINE       the file has at least LINE lines
	refusal:CODE    CODE is a constant of RefusalCode.java
	absent:PATH:RE  RE matches no line of PATH, file or folder
	"""
	if token.startswith("refusal:"):
		code = token.split(":", 1)[1]
		return None if re.search(rf"\b{code}\b", refusal_text) else f"refusal code not found: {code}"
	if token.startswith("absent:"):
		_, path, pattern = token.split(":", 2)
		target = ROOT / path
		if not target.exists():
			return f"path not found: {path}"
		files = [target] if target.is_file() else [p for p in target.rglob("*") if p.is_file()]
		rx = re.compile(pattern)
		for f in files:
			try:
				text = f.read_text(encoding="utf-8", errors="ignore")
			except OSError:
				continue
			if rx.search(text):
				return f"pattern {pattern!r} found in {f.relative_to(ROOT)}"
		return None
	m = re.fullmatch(r"(.+):(\d+)", token)
	if m:
		path, line = m.group(1), int(m.group(2))
		target = ROOT / path
		if not target.is_file():
			return f"file not found: {path}"
		count = len(target.read_text(encoding="utf-8", errors="ignore").splitlines())
		return None if count >= line else f"{path} has {count} lines, not {line}"
	return None if (ROOT / token).exists() else f"path not found: {token}"


def validate(rows, items):
	errors = []
	refusal_text = REFUSALS.read_text(encoding="utf-8")
	ids = {r["id"] for r in rows}
	item_ids = {i["id"] for i in items}
	covered = {}
	for it in items:
		for cell in filter(None, it["cells"].split(";")):
			covered.setdefault(cell, []).append(it)
	by_id = {r["id"]: r for r in rows}
	for r in rows:
		for t in TOOLS:
			s = r[t]
			if s not in ICONS:
				errors.append(f"{r['id']}: bad status {s!r} in {t}")
				continue
			cell = f"{r['id']}.{t}"
			kinds = {i["type"] for i in covered.get(cell, [])}
			if s == "missing" and "gap" not in kinds:
				errors.append(f"{cell}: missing without a gap")
			if s == "unknown" and "probe" not in kinds:
				errors.append(f"{cell}: unknown without a probe")
		for token in filter(None, r["evidence"].split(";")):
			e = check_evidence(token, refusal_text)
			if e:
				errors.append(f"{r['id']}: {e}")
		if not r["evidence"]:
			errors.append(f"{r['id']}: no evidence")
		if r["tla"] == "ok" and r["filmstrip"] == "ok" and not r["best"]:
			errors.append(f"{r['id']}: overlap without a best tool")
	for it in items:
		if it["step"] not in STEPS:
			errors.append(f"{it['id']}: unknown step {it['step']!r}")
		if it["kind"] not in KIND_NAMES:
			errors.append(f"{it['id']}: unknown kind {it['kind']!r}")
		for dep in filter(None, it["depends"].split(";")):
			if dep not in item_ids:
				errors.append(f"{it['id']}: depends on unknown {dep}")
		want = {"gap": "missing", "probe": "unknown"}.get(it["type"])
		if want is None:
			errors.append(f"{it['id']}: bad type {it['type']!r}")
			continue
		for cell in filter(None, it["cells"].split(";")):
			rid, _, tool = cell.partition(".")
			if rid not in ids or tool not in TOOLS:
				errors.append(f"{it['id']}: bad cell {cell}")
			elif by_id[rid][tool] != want:
				errors.append(f"{it['id']}: cell {cell} is {by_id[rid][tool]}, not {want}")
	return errors


def cells_text(item):
	parts = []
	for cell in filter(None, item["cells"].split(";")):
		rid, _, tool = cell.partition(".")
		parts.append(f"{rid}, {TOOL_NAMES[tool]}")
	return " · ".join(parts)


def render(rows, items):
	out = []
	w = out.append
	w("# Specification gaps of the proof chain")
	w("")
	w("`.claude/skills/maintain-proof-chain-roadmap/scripts/chain_gaps.py` generates this file from `chain-gaps.tsv` and `chain-gap-items.tsv`. Edit the TSV files, then run `python3 -I .claude/skills/maintain-proof-chain-roadmap/scripts/chain_gaps.py`.")
	w("")
	w("This file is the reference annex of the [proof-chain roadmap](../proof-chain-roadmap.md). For each element the chain needs, it states which tool handles it, with evidence that the script checks.")
	w("")
	w("## Legend")
	w("")
	w("- 🟢 The tool handles the element.")
	w("- 🟡 The information can be written, but no tool checks it, or the tool covers only part of it.")
	w("- 🔴 The tool should handle the element and does not. Each 🔴 has a numbered gap.")
	w("- ➖ The element is not this tool's job.")
	w("- ❔ The cell is not checked. Each ❔ has a numbered probe.")
	w("")
	w("## Which tool handles what")
	w("")
	w("The last column is filled only where Filmstrip and the TLA+ plugin overlap.")
	w("")
	w("| | Element | " + " | ".join(TOOL_NAMES[t] for t in TOOLS) + " | Best fit |")
	w("|---|---|" + ":-:|" * len(TOOLS) + "---|")
	groups = []
	for r in rows:
		if r["group"] not in groups:
			groups.append(r["group"])
	for g in groups:
		w(f"| | **{g}** |" + " |" * (len(TOOLS) + 1))
		for r in (x for x in rows if x["group"] == g):
			icons = " | ".join(ICONS[r[t]] for t in TOOLS)
			w(f"| {r['id']} | {r['element']} | {icons} | {r['best']} |")
	w("")
	notes = [r for r in rows if r["note"]]
	if notes:
		w("Notes on some rows:")
		w("")
		for r in notes:
			w(f"- **{r['id']}.** {r['note']}")
		w("")
	gaps = [i for i in items if i["type"] == "gap"]
	probes = [i for i in items if i["type"] == "probe"]
	w("## The gaps, by stage of the roadmap")
	w("")
	for step, title in STEPS.items():
		in_step = [i for i in gaps if i["step"] == step]
		if not in_step:
			continue
		w(f"### {title}")
		w("")
		for i in in_step:
			dep = f" Depends on {', '.join(i['depends'].split(';'))}." if i["depends"] else ""
			w(f"- **{i['id']}** ({cells_text(i)}, {KIND_NAMES[i['kind']]}). {i['description']}{dep}")
		w("")
	core = [i for i in gaps if i["kind"] in CORE_KINDS]
	w("## The changes to useCore")
	w("")
	w(f"These {len(core)} gaps change the grammar, the evaluator or the checker of useCore. Each one follows the three-role procedure of the protocol.")
	w("")
	for i in core:
		w(f"- **{i['id']}**, {KIND_NAMES[i['kind']]}. {i['description']}")
	w("")
	w("## The probes to write")
	w("")
	for i in probes:
		w(f"- **{i['id']}** ({cells_text(i)}). {i['description']}")
	w("")
	counts = {s: sum(r[t] == s for r in rows for t in TOOLS) for s in ICONS}
	w("## Totals")
	w("")
	w(f"{len(rows)} elements, {len(gaps)} gaps and {len(probes)} probes. {len(core)} of the gaps change useCore.")
	w("")
	w("| Status | Cells |")
	w("|---|--:|")
	for s, icon in ICONS.items():
		w(f"| {icon} | {counts[s]} |")
	w("")
	return "\n".join(out)


def main():
	rows = read("chain-gaps.tsv")
	items = read("chain-gap-items.tsv")
	errors = validate(rows, items)
	if errors:
		for e in errors:
			print("ERROR", e)
		return 1
	gaps = sum(i["type"] == "gap" for i in items)
	probes = sum(i["type"] == "probe" for i in items)
	print(f"chain gaps OK: {len(rows)} rows, {gaps} gaps, {probes} probes")
	if "--check" not in sys.argv:
		(DATA / "chain-gaps.md").write_text(render(rows, items), encoding="utf-8")
		print("wrote docs/proof-chain/chain-gaps.md")
	return 0


if __name__ == "__main__":
	sys.exit(main())
