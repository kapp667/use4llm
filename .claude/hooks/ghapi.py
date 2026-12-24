#!/usr/bin/env python3
"""Read the `gh api` calls of a Bash command, for the PreToolUse hooks in this folder.

As a script, it reads a PreToolUse event on stdin and prints the text that the command would
publish to a pull request, an issue or a comment: each field value, with `-F key=@file` read from
the event's cwd, and each `--input` file. It prints nothing when the command publishes no such text.
It exits 1, with the cause on stderr, when that text holds a match of ci/leak.pattern or cannot be read.
"""
import json, os, pathlib, re, shlex, sys

PUBLISHES = re.compile(r"(^|/)repos/[^/]+/[^/]+/(pulls|issues)(/|$)")
VALUE_FLAGS = {"-H", "--header", "-q", "--jq", "-t", "--template", "--hostname", "--cache", "-p", "--preview"}
FIELD_FLAGS = {"-f": False, "--raw-field": False, "-F": True, "--field": True}  # flag -> reads @file


def calls(command):
	"""Return one dict per `gh api` call: method, path, fields [(key, value, reads_file)], input."""
	lex = shlex.shlex(command, posix=True, punctuation_chars=True)
	lex.whitespace_split = True
	toks = list(lex)
	out = []
	for i in range(len(toks) - 1):
		if toks[i] != "gh" or toks[i + 1] != "api":
			continue
		c = {"method": None, "path": None, "fields": [], "input": None}
		j = i + 2
		while j < len(toks) and not set(toks[j]) <= set("();<>|&"):
			t = toks[j]
			flag, eq, val = t.partition("=") if t.startswith("--") else (t, "", "")
			if flag in FIELD_FLAGS or flag in ("-X", "--method", "--input") or flag in VALUE_FLAGS:
				if not eq:
					j += 1
					val = toks[j] if j < len(toks) else ""
				if flag in FIELD_FLAGS:
					k, _, v = val.partition("=")
					c["fields"].append((k, v, FIELD_FLAGS[flag]))
				elif flag in ("-X", "--method"):
					c["method"] = val.upper()
				elif flag == "--input":
					c["input"] = val
			elif t.startswith("-X") and len(t) > 2:
				c["method"] = t[2:].upper()
			elif not t.startswith("-") and c["path"] is None:
				c["path"] = t.lstrip("/")
			j += 1
		c["method"] = c["method"] or ("POST" if c["fields"] or c["input"] else "GET")
		out.append(c)
	return out


def field(c, key):
	return next((v for k, v, _ in c["fields"] if k == key), None)


def leak_pattern():
	return re.compile((pathlib.Path(__file__).resolve().parents[2] / "ci/leak.pattern").read_text().strip())


def published(c, cwd):
	"""Yield (label, text) for each piece of text the call publishes.

	The label names what GitHub receives, never the local path of a file read, which is not published.
	"""
	for k, v, reads_file in c["fields"]:
		if reads_file and v.startswith("@"):
			if v == "@-":
				raise OSError(f"-F {k}=@- reads stdin, which the hook cannot see; pass a file")
			v = pathlib.Path(os.path.join(cwd, v[1:])).read_text()
		yield f"field {k}", v
	if c["input"]:
		yield "--input", pathlib.Path(os.path.join(cwd, c["input"])).read_text()


def main():
	ev = json.load(sys.stdin)
	cwd = ev.get("cwd") or "."
	leak = leak_pattern()
	texts, hits = [], []
	for c in calls((ev.get("tool_input") or {}).get("command") or ""):
		if c["method"] == "GET" or not PUBLISHES.search(c["path"] or ""):
			continue
		for label, text in published(c, cwd):
			texts.append(f"## {label}\n{text}")
			for n, line in enumerate(text.splitlines(), 1):
				if leak.search(line.replace("noreply@anthropic.com", "")):
					hits.append(f"{label}:{n}: {line.strip()[:200]}")
	if hits:
		sys.exit("a local path, a session id or an address (ci/leak.pattern):\n" + "\n".join(hits))
	print("\n".join(texts))


if __name__ == "__main__":
	try:
		main()
	except (OSError, ValueError) as e:
		sys.exit(f"cannot read what the gh api call publishes: {e}")
