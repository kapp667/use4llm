Extends pstack skills/poteto-mode/playbooks/pause-safely.md, skills/poteto-mode/playbooks/session-pickup.md, skills/show-me-your-work/SKILL.md.

# Make decisions and work persist

**You own a trail that survives a compaction, a new container and a repeated question.**

1. When the owner has to repeat a decision, treat it as a bug: in the same turn, write the
   decision where the next agent reads it (this skill, the protocol, the session rules) and log
   it. A rule, gate or hook you fix applies in this session too, not from the next one.
2. Keep a handoff file and the protocol's checkboxes current, so the work survives a compaction.
   Re-read both after one.
3. Before a session ends, put in the repository everything a fresh container needs. For the TLA+
   work, that is `prototypes/use-to-tla/RESUME.md` and the unit records. A new session reads them
   first.
4. "go", "oui" and "je valide" approve the step you proposed. Carry it out to the end without
   asking again. After a budget top-up, spend it on the goal the owner named. Start a new
   phase only when the owner says so.
5. Durable briefs, skills and scripts go in the repo. The owner's own mode-keeping setup (output
   style, session rules, settings) stays local.

**Reply:** what is on disk and where, what the handoff and the protocol say now, and the first
action on resume.
