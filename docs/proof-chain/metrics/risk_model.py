"""Risk covered by the TLA+ plugin after each addition, for two corpora of USE models.

Usage: python3 -I risk_model.py REPO

Risk covered = sum over categories of weight x coverage rate x acceptance.
- acceptance is measured: the share of models with operations that the plugin
  accepts once the additions so far are supported (see use_corpus.py).
- weights, coverage rates and costs are estimates. They are the constants below.
"""
import re
import subprocess
import sys

sys.path.insert(0, __file__.rsplit("/", 1)[0])
import use_corpus as u  # noqa: E402

CATEGORIES = [
	("Wrong local computation", 25),
	("Invariant broken after a sequence of calls", 15),
	("Concurrency: races, deadlocks, starvation", 10),
	("Errors, faults, overflows", 15),
	("Code drifts from the specification", 10),
	("Misunderstood requirement", 15),
	("Outside the model", 10),
]
# (name, constructs unlocked, cost in plugin units, coverage rates per category or None to keep the previous rates)
STEPS = [
	("Plugin at the end of the week", [], 0.0, [.10, .60, .60, .15, 0, .15, 0]),
	("+ postconditions", ["postcondition"], 0.5, [.30, .60, .60, .15, 0, .15, 0]),
	("+ enumerations", ["enum"], 0.3, None),
	("+ inheritance and abstract classes", ["generalization"], 1.5, None),
	("+ aggregation and composition", ["aggregation_composition"], 0.5, [.30, .65, .60, .15, 0, .15, 0]),
	("+ rest of ordinary UML", ["ordered_end", "derived", "for_loop", "association_class", "qualifier", "existential_inv"], 2.9, None),
	("+ expected errors", [], 1.2, [.30, .65, .60, .45, 0, .15, 0]),
	("+ aligned arithmetic", [], 1.2, [.30, .65, .60, .55, 0, .15, 0]),
	("+ verdict registry", [], 1.0, [.30, .65, .60, .55, 0, .20, 0]),
]
CORPORA = [("USE shipped examples", "use-core/src/main/"), ("USE GUI tests", "use-gui/src/it/")]


def models_with_operations(repo, prefix):
	files = subprocess.run(["git", "-C", repo, "ls-files", "*.use"], capture_output=True, text=True, check=True).stdout.split()
	out = []
	for f in files:
		if not f.startswith(prefix):
			continue
		with open(f"{repo}/{f}", encoding="utf-8", errors="ignore") as h:
			text = u.strip_comments(h.read())
		if not u.OPS.search(text):
			continue
		hit = {c for c, rx in u.CONSTRUCTS.items() if re.search(rx, text, re.M)}
		if "abstract_class" in hit:
			hit.discard("abstract_class")
			hit.add("generalization")
		out.append(frozenset(hit))
	return out


def main():
	repo = sys.argv[1]
	ceiling = sum(w * r for (_, w), r in zip(CATEGORIES, STEPS[-1][3]))
	print(f"ceiling with full acceptance: {ceiling:.1f} points")
	for name, prefix in CORPORA:
		models = models_with_operations(repo, prefix)
		print(f"\n{name}: {len(models)} models with operations")
		print("step\tcost\tcumulative cost\taccepted\tacceptance\trisk covered")
		done, rates, cum = set(), None, 0.0
		for step, unlocks, cost, new_rates in STEPS:
			done |= set(unlocks)
			rates = new_rates or rates
			cum += cost
			accepted = sum(1 for m in models if m <= done)
			share = accepted / len(models)
			risk = sum(w * r for (_, w), r in zip(CATEGORIES, rates)) * share
			print(f"{step}\t{cost:.1f}\t{cum:.1f}\t{accepted}\t{round(100 * share)} %\t{risk:.1f}")


if __name__ == "__main__":
	main()
