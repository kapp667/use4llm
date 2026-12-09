#!/usr/bin/env python3
"""PreToolUse guard registered in .claude/settings.json for AskUserQuestion.

The lead asks the owner only about the topics in ALLOWED, and only after running
.claude/skills/use-mode/decide.md. Each question's text must end with a line that starts with
"Decide:" and names the section of decide.md that stopped. Input that cannot be read is refused
(fail closed).
"""
import json, sys

ALLOWED = ("Budget", "Deploy", "Deletion", "Force-push", "Guard", "Consent")
HINT = ("Run .claude/skills/use-mode/decide.md first: it answers most questions. Ask only "
        "when it cannot.")


def refuse(msg):
    print("ask-only-allowed: " + msg, file=sys.stderr)
    sys.exit(2)


try:
    ev = json.load(sys.stdin)
    questions = (ev.get("tool_input") or {}).get("questions") or []
    asked = [(str(q.get("header") or "").strip(), str(q.get("question") or "")) for q in questions]
except Exception as e:
    refuse(f"cannot read the hook input ({type(e).__name__}); question refused.")

allowed = {a.lower() for a in ALLOWED}
for h, text in asked:
    if h.lower() not in allowed:
        refuse(f"header {h!r} is not an owner topic; allowed: {', '.join(ALLOWED)}. {HINT}")
    if not any(line.strip().startswith("Decide:") for line in text.splitlines()):
        refuse(f"question {h!r} has no line starting with 'Decide:' that names the section of "
               f"decide.md that stopped. {HINT}")
sys.exit(0)
