#!/usr/bin/env python3
"""Closure of the USE-engine zone's CI entry points.

Usage: closure.py <repo root>
Prints "<path>\t<caller>\t<how>" for every script reached from the entry points, following
`bash x`, `./x`, `"$var/x"`, `. x` / `source x`, `python3 [-I] x`, and importlib.spec_from_file_location
in Python. Variables are resolved from the patterns these scripts use ($here, $root, $(dirname ...)/..).
"""
import os
import re
import sys

ROOT = os.path.abspath(sys.argv[1])
ENTRIES = [
	(".github/workflows/pr.yml#maven", "ci/check-jar-source.sh"),
	(".github/workflows/pr.yml#maven", "use-assembly/check-plugins.sh"),
	(".github/workflows/pr.yml#use-skills", "ci/skill-checks.sh"),
]
SH_REF = re.compile(r'(?:^|[\s;(&|])(?:bash\s+|\.\s+|source\s+|python3\s+(?:-I\s+)?)?"?([\w$/{}.()"-]*?[\w-]+\.(?:sh|py))"?')
PY_REF = re.compile(r'os\.path\.join\(HERE,\s*((?:"[^"]+",?\s*)+)\)')


def resolve(tok, script):
	d = os.path.dirname(script)
	tok = tok.replace('"', "")
	tok = re.sub(r'^\$\(dirname \$\{BASH_SOURCE\[0\]\}\)', d, tok)
	tok = re.sub(r'^\$\{?here\}?', d, tok)
	tok = re.sub(r'^\$\{?root\}?', ROOT, tok)
	if "$" in tok:
		return None
	for base in (ROOT, d):
		p = os.path.normpath(os.path.join(base, tok))
		if os.path.isfile(p):
			return p
	return None


def refs(script):
	text = open(script, encoding="utf-8").read()
	out = []
	if script.endswith(".py"):
		for m in PY_REF.finditer(text):
			parts = re.findall(r'"([^"]+)"', m.group(1))
			p = os.path.normpath(os.path.join(os.path.dirname(script), *parts))
			if p.endswith((".py", ".sh")) and os.path.isfile(p):
				out.append((p, "importlib"))
		return out
	# skill-checks.sh's `cd "$(dirname ...)/.."` makes ROOT the working directory, which resolve() tries first.
	for line in text.splitlines():
		code = line.split("#", 1)[0] if not line.lstrip().startswith("#") else ""
		for m in SH_REF.finditer(code):
			p = resolve(m.group(1), script)
			if p and p != script:
				how = "source" if re.search(r'(^|\s)(\.|source)\s', code) else "python3" if p.endswith(".py") else "bash"
				out.append((p, how))
	return out


seen = {}
queue = [(os.path.join(ROOT, e), caller, "run step") for caller, e in ENTRIES]
while queue:
	p, caller, how = queue.pop(0)
	rel = os.path.relpath(p, ROOT)
	if rel in seen:
		continue
	seen[rel] = (caller, how)
	for q, h in refs(p):
		queue.append((q, rel, h))
for rel, (caller, how) in seen.items():
	print("%s\t%s\t%s" % (rel, caller, how))
