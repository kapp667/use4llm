#!/usr/bin/env python3
"""Prefix plugins/ to the paths of the plugin source folders in the live files that name them.

P4 of plugins/docs/monorepo-migration-plan.md moved .claude/, ci/, .github/workflows/, prototypes/,
p2p/ and CLAUDE.md from plugins/ to the root. A plugin source folder stays under plugins/, so each
path to one in those files gains the plugins/ prefix. Records of the past keep their paths:
prototypes/use-to-tla/units/, every evidence/ folder, the two decision logs and the briefs of the
finished steps.

Usage: ci/rewrite-plugin-paths.py [--records | --check]
With no option, rewrites every file in place, except the "## Coverage record" section of a skill,
and prints each changed file. With --records, rewrites only those sections. With --check, changes
nothing, prints each file that either run would still change, and exits 1 if there is one.
A second run of either mode changes nothing.
"""

import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SELF = Path(__file__).resolve().relative_to(ROOT).as_posix()
PLUGINS = (
	"AssociationExtendPlugin", "ExamplePluginService", "FilmstripTransformation", "ModelValidator",
	"Monitor", "MyPluginServiceUsage", "OCLComplexityPlugin", "ObjectToClass", "TlaPlugin", "XMIHandler",
)
# A plugin folder name and a slash, not the end of a longer name and not already under plugins/.
FOLDER = re.compile(rb"(?<![\w.-])(?<!plugins/)(" + "|".join(PLUGINS).encode() + rb")/")
# The coverage record of a verification skill runs to the next "## " heading. Its sync commit
# moves in the same change, so its paths are rewritten in a commit of their own.
COVERAGE = re.compile(rb"(?ms)^## Coverage record\n.*?(?=^## |\Z)")
SCOPE = (".claude", ".github/workflows", "ci", "p2p", "prototypes", "CLAUDE.md", "plugins/TlaPlugin/gate.sh")
PAST = re.compile(
	r"^prototypes/use-to-tla/units/|(^|/)evidence/|^p2p/tla-plugin/briefs/step"
	r"|^p2p/tla-plugin/decisions\.tsv$|^prototypes/use-to-tla/tla-protocol-log\.tsv$"
)
# Paths that FOLDER cannot see: a folder name with no slash, a parent folder, a path relative to plugins/.
EXACT = {
	"plugins/TlaPlugin/gate.sh": [(b'REPO=$(cd "$HERE/.." && pwd)', b'REPO=$(cd "$HERE/../.." && pwd)')],
	"plugins/TlaPlugin/src/test/java/org/tzi/use/tla/support/Env.java": [(b'"../p2p/', b'"../../p2p/')],
	".claude/skills/verify-tla-plugin-model/planted-routes.sh": [
		(b"git ls-files TlaPlugin ci ", b"git ls-files plugins/TlaPlugin ci "),
	],
	".claude/skills/verify-tla-plugin-model/check.py": [(b'ROOT / "TlaPlugin"', b'ROOT / "plugins" / "TlaPlugin"')],
	"plugins/README.md": [(b"](prototypes/", b"](../prototypes/")],
	# The list of units is in plugins/README.md. The root README.md is the README of USE.
	"prototypes/use-to-tla/ci/readme-units.py": [
		(b"the root README.md mentions", b"plugins/README.md mentions"),
		(b"(default: README.md at the repository root)", b"(default: plugins/README.md)"),
		(b'"..", "..", "..", "README.md"', b'"..", "..", "..", "plugins", "README.md"'),
	],
	# The log keeps its past, but check-run.py reads the production folder of its copy-check rows.
	"p2p/tla-plugin/decisions.tsv": [(b"production=../../TlaPlugin\t", b"production=../../plugins/TlaPlugin\t")],
}


def tracked(paths):
	out = subprocess.run(["git", "ls-files", "-z", "--", *paths], cwd=ROOT, check=True, capture_output=True)
	return [p for p in out.stdout.decode().split("\0") if p]


def prefix(text, records):
	"""Prefixes the folder paths outside the coverage records, or with records=True only inside them."""
	parts, at = [], 0
	for m in COVERAGE.finditer(text):
		parts += [text[at:m.start()], m.group()]
		at = m.end()
	parts.append(text[at:])
	return b"".join(FOLDER.sub(rb"plugins/\1/", p) if (i % 2 == 1) == records else p for i, p in enumerate(parts))


def rewrite(path, text, in_scope, records):
	"""Returns the rewritten text, or raises ValueError for an EXACT edit that matches neither form."""
	if in_scope:
		text = prefix(text, records)
	for old, new in [] if records else EXACT.get(path, []):
		if old not in text and new not in text:
			raise ValueError(f"{path}: neither {old.decode()!r} nor {new.decode()!r} is in the file")
		text = text.replace(old, new)
	return text


def main():
	args = sys.argv[1:]
	if args not in ([], ["--records"], ["--check"]):
		sys.exit(__doc__.split("\n\n")[2])
	check = args == ["--check"]
	scope = {p for p in tracked(SCOPE) if not PAST.search(p) and p != SELF}
	pending = 0
	for path in sorted(scope | set(EXACT)):
		data = (ROOT / path).read_bytes()
		if b"\0" in data:
			continue
		try:
			new = rewrite(path, data, path in scope, args == ["--records"])
			if check:
				new = rewrite(path, new, path in scope, True)
		except ValueError as e:
			sys.exit(f"rewrite-plugin-paths: {e}")
		if new != data:
			pending += 1
			print(path)
			if not check:
				(ROOT / path).write_bytes(new)
	if check and pending:
		sys.exit(1)


if __name__ == "__main__":
	main()
