# Verification skills for unit U5: the `Map` type in USE

## Goal
USE must never report success wrongly: every answer is right, or an explicit error. U5 adds
`Map(K, V)`, the literal `Map{k |-> v, ...}`, `->get(k)` (undefined on a missing key),
`->keys()` and `->put(k, v)` (a new map; an existing key gets the new value). Keys print in
sorted order; equality is on pairs. Add the verification that goes with that change, as the
upkeep loop of `$PLUGINS/.claude/skills/use-mode/SKILL.md` asks (read only
"Changes to USE itself" and "Upkeep loop").

## Inputs
- Worktree `<wt>` = `$SCRATCH/use-u5`,
  branch `u5-tests`: fork TLA+ de1eec7 plus the U5 tests and code. Build the jar first. Commit
  there; do not push.
- Spec: `$SCRATCH/u5/evidence/spec-u5.md`,
  with its TLA+ judge in `probes/`. Do not open `hidden/` or `fix-1.diff`.
- `source $SCRATCH/s3env.sh` for
  `$USE_RELEASE` and `TLA2TOOLS`; it puts `forklock` on PATH. Run Maven and jar runs as
  `forklock <command>`; never nest it. Close stdin (`< /dev/null`).

## Do
1. **verify-use** (pstack `maintain-verification-skill`, scoped to this change): add a
   `features/map.md` and one journey through the real shell, its expected output from a real
   transcript, never typed. `scripts/prove.sh <dir>` gives ALL PASS.
2. **A formal check** (pstack `create-formal-verification-skill`): the smallest one that fits,
   either a new `verify-map` skill modeled on `verify-powerset`, or a new scope in
   `verify-powerset` if that reads better. Promise: for every map of a small scope (keys and
   values from small sets, every subset of keys) and every key, `put`, `get`, `keys`, equality
   and the printed text equal a Python model, in one batch through the real jar. Show it failing
   on one broken variant of the production code built in a scratch copy and never committed
   (for example a `put` that drops the old keys, or printing in insertion order). Record the
   coverage and the sync commit, and wire it into `ci/skill-checks.sh` as the other formal
   skills are.
3. **Stale skills.** For any other formal skill that `ci/verification-sync.sh` reports STALE,
   rerun its check; when its model's steps are unchanged, move its sync commit and write why.
4. **CI.** `ci/skill-checks.sh "$USE_RELEASE"` gives ALL SKILL CHECKS PASS and
   `ci/verification-sync.sh` reports IN SYNC. `git status --ignored .claude/skills` shows no file
   your skills need as ignored.
5. **Commit** skills and CI wiring only, one commit, each file's line endings kept, message
   ending with only `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` (use
   `git commit -F` if a hook blocks).

Never edit production code or tests in `<wt>`. If the shell does not do what the spec says, stop
and report it with the transcript.

Report under 250 words: each step with its command and exit code, the scope, the broken variant
and the check's output on it, every bug found and not fixed, one line each.

Budget: $3
