#!/usr/bin/env python3
"""PreToolUse guard for the TLA+ work, registered in .claude/settings.json on branch `TLA+`.

Remove it, with its settings entry, once the TLA+ plugin exists and the owner merges into develop.

Every PR of the TLA+ work targets `TLA+`, and nothing is merged into `develop` until the plugin
exists. On a `gh api` call it refuses a PR created or retargeted to `develop`, unless its title
says "do not merge", and a merge of a PR whose base is not `TLA+`. It also refuses any PR created,
changed or merged in kapp667/use4llm-plugins. That repository is frozen, and its code lives in `plugins/` here.
"""
import json, os, re, subprocess, sys

sys.dont_write_bytecode = True
sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from ghapi import calls, field

PULL = re.compile(r"repos/([^/]+)/([^/]+)/pulls(?:/(\d+))?(/merge)?/?$")
FROZEN = {"kapp667/use4llm-plugins"}


def deny(reason):
	print(json.dumps({"hookSpecificOutput": {"hookEventName": "PreToolUse",
		"permissionDecision": "deny", "permissionDecisionReason": "tla-pr-target: " + reason}}))
	sys.exit(0)


def pr_base(owner, repo, number, cwd):
	r = subprocess.run(["gh", "api", f"repos/{owner}/{repo}/pulls/{number}", "--jq", ".base.ref"],
		capture_output=True, text=True, timeout=20, cwd=cwd)
	return r.stdout.strip() if r.returncode == 0 else None


ev = json.load(sys.stdin)
command = (ev.get("tool_input") or {}).get("command") or ""
if not re.search(r"\bgh\s+api\b", command):
	sys.exit(0)
try:
	found = calls(command)
except ValueError as e:
	deny(f"cannot parse the gh api command ({e})")
for c in found:
	m = PULL.search(c["path"] or "")
	if c["method"] == "GET" or not m:
		continue
	owner, repo, number, merge = m.groups()
	if f"{owner}/{repo}".lower() in FROZEN:
		deny(f"{owner}/{repo} is frozen and takes no new PR; open the PR to `TLA+` of kapp667/use4llm")
	if merge:
		base = pr_base(owner, repo, number, ev.get("cwd") or None)
		if base != "TLA+":
			deny(f"PR {number} has base {base or '(unreadable)'}; during the TLA+ work only a PR to `TLA+` is merged")
	elif field(c, "base") == "develop" and "do not merge" not in (field(c, "title") or "").lower():
		deny("a PR of the TLA+ work targets `TLA+`, not `develop`; only a PR titled 'do not merge' may target develop")
sys.exit(0)
