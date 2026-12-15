"""Count which USE models use the constructs that the TLA+ plugin refuses today.

Usage: python3 -I use_corpus.py REPO
Each model is a .use file. A construct is detected by a regular expression on the
file with comments removed, so the counts are an approximation.
"""
import re
import subprocess
import sys
from collections import Counter

CONSTRUCTS = {
	"generalization": r"^\s*(abstract\s+)?class\s+\w+\s*<",
	"abstract_class": r"^\s*abstract\s+class\b",
	"enum": r"^\s*enum\s+\w+",
	"postcondition": r"^\s*post\b",
	"derived": r"\bderived?\s*[:=]",
	"ordered_end": r"\bordered\b",
	"for_loop": r"\bfor\s+\w+\s+in\b",
	"existential_inv": r"\bexistential\s+inv\b",
	"association_class": r"^\s*associationclass\b",
	"aggregation_composition": r"^\s*(aggregation|composition)\b",
	"qualifier": r"\bqualifier\b",
	"real_type": r":\s*Real\b",
	"datatype": r"^\s*datatype\b",
}
GROUPS = {
	"shipped examples": re.compile(r"^use-core/src/main/"),
	"GUI integration tests": re.compile(r"^use-gui/src/it/"),
	"use-core tests": re.compile(r"^use-core/src/test/"),
	"TLA+ work": re.compile(r"^(prototypes/use-to-tla|p2p/tla-plugin|plugins/TlaPlugin|\.claude/skills/(verify-tla|verify-process|tla-))"),
}
OPS = re.compile(r"^\s*operations\b", re.M)


def greedy(models):
	"""Order constructs by how many models each unlocks once the previous ones are supported."""
	left = {c for m in models for c in m}
	done, order = set(), []
	base = sum(1 for m in models if not m)
	while left:
		best = max(sorted(left), key=lambda c: sum(1 for m in models if m and m <= done | {c}))
		gain = sum(1 for m in models if m and m <= done | {best}) - sum(1 for m in models if m and m <= done)
		done.add(best)
		left.discard(best)
		order.append((best, gain))
	return base, order


def strip_comments(text):
	text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
	return re.sub(r"(--|//).*", "", text)


def main():
	repo = sys.argv[1]
	files = subprocess.run(["git", "-C", repo, "ls-files", "*.use"], capture_output=True, text=True, check=True).stdout.split()
	for gname, grx in list(GROUPS.items()) + [("all", re.compile(""))]:
		chosen = [f for f in files if grx.search(f)]
		if not chosen:
			continue
		uses = Counter()
		models, with_ops = [], 0
		for f in chosen:
			with open(f"{repo}/{f}", encoding="utf-8", errors="ignore") as h:
				text = strip_comments(h.read())
			hit = frozenset(c for c, rx in CONSTRUCTS.items() if re.search(rx, text, re.M))
			uses.update(hit)
			models.append(hit)
			with_ops += bool(OPS.search(text)) and not hit
		accepted = sum(1 for m in models if not m)
		print(f"== {gname}: {len(chosen)} models, {accepted} accepted ({round(100 * accepted / len(chosen))} %), {with_ops} accepted with operations")
		for c, n in uses.most_common():
			print(f"   uses {c}\t{n}\t{round(100 * n / len(chosen))} %")
		base, order = greedy(models)
		cum = base
		for c, g in order:
			cum += g
			print(f"   unlock {c}\t+{g}\t-> {cum} ({round(100 * cum / len(chosen))} %)")


if __name__ == "__main__":
	main()
