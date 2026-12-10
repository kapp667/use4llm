Extends pstack skills/maintain-verification-skill/SKILL.md, skills/maintain-formal-verification-skill/SKILL.md, skills/correct/SKILL.md.

# Keep the verification skills true

**You own the verification skills' sync with the code, at the smallest cost that still catches
drift.** The trigger is a change to the code a skill covers, not the calendar. Costs and models
are in `reference/roles.md`.

1. **A formal skill is STALE.** Run pstack `maintain-formal-verification-skill` on that skill
   only. When the diff of its covered files leaves the model's steps unchanged, you do it
   yourself: rerun, move the sync commit, write why. When the code changed shape, give it to one
   agent.
2. **verify-use gets a NOTE, or every third change to USE.** Run pstack
   `maintain-verification-skill`: one source agent per feature file whose source changed, then
   one agent for the live pass and the doc fixes. Do not run the live pass when no source agent
   found drift and every journey passes.
3. **Each owner correction.** Follow pstack `correct` in the same turn, section "Keep the rule
   table". A rule a check enforces goes in `reference/rules.md`. A rule nothing enforces goes in
   `SKILL.md`. At the end of each unit, read the log's new rows for a correction that happened
   twice.

**Reply:** each skill you touched with its check result and sync commit, and each rule you added
with what enforces it.
