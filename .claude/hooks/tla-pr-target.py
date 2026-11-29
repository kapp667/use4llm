#!/usr/bin/env python3
"""PreToolUse guard for the TLA+ work, registered in .claude/settings.json on branch `TLA+`.

Remove it, with its settings entry, once the TLA+ plugin exists and the owner merges into develop.

Every PR made during the TLA+ work targets the `TLA+` branch, and nothing is merged into
`develop` until the plugin exists (session rules, tla-protocol.md; use-mode Shipping).
A showcase PR to `develop` is allowed only when its title says "do not merge".
"""
import json, sys

ev = json.load(sys.stdin)
tool = ev.get("tool_name", "")
inp = ev.get("tool_input", {}) or {}
base = inp.get("base")
title = (inp.get("title") or "").lower()
reason = None
if tool.endswith("create_pull_request") and base == "develop" and "do not merge" not in title:
    reason = "a PR made during the TLA+ work targets `TLA+`, not `develop`; only a showcase PR titled 'do not merge' may target develop"
elif tool.endswith("update_pull_request") and base == "develop":
    reason = "do not retarget a PR to `develop` during the TLA+ work; PRs target `TLA+`"
elif tool.endswith("merge_pull_request"):
    reason = None  # checked below on the PR's base, which the call does not carry
if tool.endswith("merge_pull_request") and inp.get("repo") in ("use4llm", "use4llm-plugins"):
    # The merge call has no base; a merge into develop is refused unless the lead names TLA+.
    msg = (inp.get("commit_title") or "") + " " + (inp.get("commit_message") or "")
    if "into TLA+" not in msg:
        reason = "during the TLA+ work a merge needs commit_title naming 'into TLA+'; nothing is merged into develop until the plugin exists"
if reason:
    print(json.dumps({"hookSpecificOutput": {"hookEventName": "PreToolUse",
        "permissionDecision": "deny", "permissionDecisionReason": "tla-pr-target: " + reason}}))
sys.exit(0)
