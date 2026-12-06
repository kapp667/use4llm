#!/usr/bin/env python3
"""PreToolUse guard registered in .claude/settings.json for AskUserQuestion.

The lead asks the owner only about the topics in ALLOWED. Spec text, USE language changes and
architecture are decided by the Decide without asking section of use-mode, not asked.
Input that cannot be read is refused (fail closed).
"""
import json, sys

ALLOWED = ("Budget", "Deploy", "Deletion", "Force-push", "Guard", "Consent")
HINT = ("Decide it by the Decide without asking section of use-mode, record the row in the log, "
        "and tell the owner in one line.")


def refuse(msg):
    print("ask-only-allowed: " + msg, file=sys.stderr)
    sys.exit(2)


try:
    ev = json.load(sys.stdin)
    tool = ev.get("tool_name")
    questions = (ev.get("tool_input") or {}).get("questions") or []
    headers = [str(q.get("header") or "").strip() for q in questions]
except Exception as e:
    refuse(f"cannot read the hook input ({type(e).__name__}); question refused.")

if tool != "AskUserQuestion":
    sys.exit(0)
allowed = {a.lower() for a in ALLOWED}
for h in headers:
    if h.lower() not in allowed:
        refuse(f"header {h!r} is not an owner topic; allowed: {', '.join(ALLOWED)}. {HINT}")
sys.exit(0)
