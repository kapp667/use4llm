"""Measure the TLA+ work on a git repository: merged PRs, dates and line volume by area.

Usage: python3 -I pr_metrics.py REPO REF SINCE
Prints one TSV row per first-parent merge, then totals by area.
"""
import re
import subprocess
import sys
from collections import defaultdict

AREAS = [
	("plugin", re.compile(r"^(plugins/TlaPlugin/|p2p/tla-plugin/|\.claude/skills/verify-tla-plugin)")),
	("prototype", re.compile(r"^(prototypes/use-to-tla/|\.claude/skills/(tla-reference|verify-process|verify-label|verify-assert|verify-powerset|verify-constants|verify-goto)|translator/|analysis/|TLA-PROTOCOL|tla-protocol)")),
	("use-core", re.compile(r"^use-core/")),
]


def git(repo, *args):
	return subprocess.run(["git", "-C", repo, *args], capture_output=True, text=True, check=True).stdout


def area_of(path):
	for name, rx in AREAS:
		if rx.search(path):
			return name
	return "other"


def main():
	repo, ref, since = sys.argv[1:4]
	rows = git(repo, "log", ref, "--first-parent", "--merges", f"--since={since}", "--date=iso-strict", "--format=%H|%ad|%s").splitlines()
	totals = defaultdict(lambda: defaultdict(int))
	print("pr\tdate\tclass\tplugin\tprototype\tuse_core\tother\ttitle")
	for line in reversed(rows):
		sha, date, title = line.split("|", 2)
		m = re.search(r"#(\d+)", title)
		pr = m.group(1) if m else "-"
		lines = defaultdict(int)
		for stat in git(repo, "diff", "--numstat", f"{sha}^1", sha).splitlines():
			a, d, path = stat.split("\t", 2)
			if a == "-":
				continue
			lines[area_of(path)] += int(a) + int(d)
		tla = lines["plugin"] + lines["prototype"]
		title_tla = re.search(r"TLA|tla|label|await|goto|assert|powerset|constant|either|enabled|map|u\d|unit", title)
		if lines["plugin"] and lines["plugin"] >= lines["prototype"]:
			cls = "plugin"
		elif lines["prototype"]:
			cls = "prototype"
		elif lines["use-core"] and title_tla:
			cls = "use-core-tla"
		else:
			cls = "other"
		if cls == "other" and tla == 0:
			pass
		totals[cls]["prs"] += 1
		for k, v in lines.items():
			totals[cls][k] += v
		totals[cls]["first"] = totals[cls].get("first") or date[:10]
		totals[cls]["last"] = date[:10]
		print(f"{pr}\t{date[:16]}\t{cls}\t{lines['plugin']}\t{lines['prototype']}\t{lines['use-core']}\t{lines['other']}\t{title[:90]}")
	print()
	print("class\tprs\tfirst\tlast\tplugin\tprototype\tuse_core\tother")
	for cls, t in totals.items():
		print(f"{cls}\t{t['prs']}\t{t['first']}\t{t['last']}\t{t['plugin']}\t{t['prototype']}\t{t['use-core']}\t{t['other']}")


if __name__ == "__main__":
	main()
