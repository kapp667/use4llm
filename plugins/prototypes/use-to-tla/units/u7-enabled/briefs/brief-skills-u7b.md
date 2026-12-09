# Verification skills for unit U7b: a failing step in `oclIsEnabled()`

## Goal
USE must never report success wrongly: every answer is right, or an explicit error. U7b changes
`p.oclIsEnabled()` so that a step that fails and is undone counts as disabled (`false`), as `step
p` refuses it and TLA+ reads it as no transition. The U7 rule "a failure other than disabled is
an error" is gone. Update the verification that U7 added, as the upkeep loop of
`$PLUGINS/.claude/skills/use-mode/SKILL.md` asks (read only "Upkeep loop").
Extend; add no new skill.

## Inputs
- Worktree `<wt>` = `$SCRATCH/use-u7b`,
  branch `u7b-tests`: fork TLA+ b2e2bc0 plus the U7b tests and code. Build the jar first. Commit
  there; do not push.
- Spec: `$SCRATCH/u7b/evidence/spec-u7b.md`,
  with its PlusCal probe in `probes/` (5 states). Do not open `hidden/` or `fix-1.diff`.
- Skills: `.claude/skills/verify-use` (`features/process.md`, the `process-enabled` journey) and the
  formal `.claude/skills/verify-process` (its `enabled_check`, interpreter, broken variants, sync
  commit). Read them in the worktree.
- `source $SCRATCH/s3env.sh` for
  `$USE_RELEASE` and `TLA2TOOLS`; it puts `forklock` on PATH. Run Maven and jar runs as
  `forklock <command>`; never nest it. Close stdin.

## Do
1. **verify-use.** Update `features/process.md` for the new rule, and add a failing-step case to
   the `process-enabled` journey, its expected output taken from a real transcript, never typed.
   `scripts/prove.sh <dir>` gives ALL PASS.
2. **verify-process**, per pstack `maintain-formal-verification-skill`: make the Python
   interpreter treat a failing step as disabled; add the spec's failing toy (or its probe's
   states) so that over every reachable state `oclIsEnabled()` equals TLC's `ENABLED`. Show the
   check failing on one broken variant of the production code built in a scratch copy and never
   committed: the U7 behavior that rethrows a failure. Move the sync commit and update covered
   files.
3. **Stale skills.** For any other formal skill that `ci/verification-sync.sh` reports STALE,
   rerun its check; when its model's steps are unchanged, move its sync commit and write why.
4. **CI.** `ci/skill-checks.sh "$USE_RELEASE"` gives ALL SKILL CHECKS PASS and
   `ci/verification-sync.sh` gives IN SYNC.
5. **Commit** skills only, one commit, each file's line endings kept, message ending with only
   `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` (use `git commit -F` if a hook blocks).

Never edit production code or tests in `<wt>`. If the shell does not do what the spec says, stop
and report it with the transcript.

Report under 250 words: each step with its command and exit code, the broken variant and the
check's output on it, every bug found and not fixed, one line each.

Budget: $2
