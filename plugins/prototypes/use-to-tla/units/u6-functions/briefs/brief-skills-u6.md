# Verification skills for unit U6: `s->functions(t)` in USE

## Goal
USE must never report success wrongly: every answer is right, or an explicit error. U6 adds the
OCL operation `s->functions(t)` on two Sets: the set of all total Maps from `s` to `t`, the form
of TLA+'s `[S -> T]`. An empty domain gives `Set{Map{}}`, an empty range gives `Set{}`, a result
past 65536 maps is an explicit error, and an undefined element in either set gives undefined.
Add the verification that goes with that change, as the upkeep loop of
`$PLUGINS/.claude/skills/use-mode/SKILL.md` asks (read only "Changes to USE
itself" and "Upkeep loop").

## Inputs
- Worktree `<wt>` = `$SCRATCH/use-u6`,
  branch `u6-tests`: fork TLA+ 100ca91 plus the U6 tests and code. Build the jar first. Commit
  there; do not push.
- Spec: `$SCRATCH/u6/evidence/spec-u6.md`,
  with its TLA+ judge in `probes/`. Do not open `hidden/` or `fix-1.diff`.
- `source $SCRATCH/s3env.sh` for
  `$USE_RELEASE` and `TLA2TOOLS`; it puts `forklock` on PATH. Run Maven and jar runs as
  `forklock <command>`; never nest it. Close stdin (`< /dev/null`).

## Do
1. **verify-use** (pstack `maintain-verification-skill`, scoped to this change): extend
   `features/map.md` (or add `features/functions.md`) and add one journey through the real shell,
   its expected output from a real transcript, never typed. `scripts/prove.sh <dir>` gives ALL PASS.
2. **The formal check** (pstack `maintain-formal-verification-skill`): add a scope to
   `verify-map` (preferred) or `verify-powerset`. Promise: for every pair of small sets `s` and `t`
   (every subset of a small key universe and of a small value universe, empty sets included),
   `s->functions(t)` prints exactly the maps a Python model enumerates, in USE's order, with size
   `|t|^|s|`, in one batch through the real jar. Show it failing on one broken variant of the
   production code built in a scratch copy and never committed (for example an enumeration that
   skips the last map, or one that returns partial maps). Update the coverage and the sync commit,
   and keep it wired into `ci/skill-checks.sh`.
3. **Stale skills.** For any other formal skill that `ci/verification-sync.sh` reports STALE,
   rerun its check; when its model's steps are unchanged, move its sync commit and write why.
4. **CI.** `ci/skill-checks.sh "$USE_RELEASE"` gives ALL SKILL CHECKS PASS and
   `ci/verification-sync.sh` reports IN SYNC. `git status --ignored .claude/skills` shows no file
   your skills need as ignored.
5. **Commit** skills and CI wiring only, one commit, each file's line endings kept, message
   ending with only `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` (use
   `git commit -F` if a hook blocks).

Never edit production code or tests in `<wt>`. If the shell does not do what the spec says, stop
and report it with the transcript. Delete scratch `target/` folders when you finish.

Report under 250 words: each step with its command and exit code, the scope, the broken variant
and the check's output on it, every bug found and not fixed, one line each.

Budget: $2.5
