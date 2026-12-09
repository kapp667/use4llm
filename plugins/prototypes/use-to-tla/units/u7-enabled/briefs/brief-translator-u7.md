# Translator unit U7: `ENABLED` from `p.oclIsEnabled()`

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/w-u7/.claude/skills/use-mode/briefs/brief-tla-translator.md`
(the shared rules of the translator units). `$SCRATCH` is
`$SCRATCH`.
The closest precedents are `prototypes/use-to-tla/units/u4a-either/` and `units/u4b-choose/`,
with `analysis/phase-s/run-u4a.sh` and `run-u4b.sh`. Read the `tla-reference` playbook
`.claude/skills/tla-reference/playbooks/tla.md` on `ENABLED`.

## What is new
USE now has `p.oclIsEnabled() : Boolean` on an object whose class has a `process` operation
(fork `TLA+`, U7). It is TLA+'s `ENABLED` of the step action of process `p`. Read
`$SCRATCH/u7/evidence/spec-u7.md` sections 2 and 3 in full: they give the semantics, the 9 states
of the judge and the expected value in each. The judge is `$SCRATCH/u7/evidence/probes/Lock.tla`
(with `Lock.cfg` and `states.txt`); `$SCRATCH/u7/evidence/claims/lock.use` is the same system in
USE. Do not open `$SCRATCH/u7/evidence/hidden/`.

## Your unit
Make the thinnest slice: where `Translator` writes an invariant, write `p.oclIsEnabled()` as
`ENABLED` of the generated step action of process `p` (the disjunct of `Next` for that process
object, with the process's identity substituted). Refuse with a message what the slice does not
place, such as `oclIsEnabled()` in an operation body or a pre or postcondition. Never drop a
construct.

Add a ticked U7 box to the protocol and tick the roadmap's U7 boxes, only with their evidence.
Append first the row of `$SCRATCH/u7/lead-log-rows.tsv` to `tla-protocol-log.tsv` as it is, then
one 8-field row per decision of yours.

## Checks (in addition to the shared ones)
Write the script `analysis/phase-s/run-u7.sh <out>`, with its judge in `analysis/phase-s/u7/`
(copy `Lock.tla`, `Lock.cfg` and `lock.use` there). The script asserts:
- on the lock model, USE's `p1.oclIsEnabled()` and `p2.oclIsEnabled()` and TLC's `ENABLED` on the
  generated spec give the same value in every reachable state, and those values match the table
  of spec section 2 (9 states). Reuse the per-state invariant harness of an earlier unit if one fits;
- the generated spec's state count equals the judge's (9 distinct states);
- a broken variant built in the out dir changes a verdict: a translation that writes `TRUE` in
  place of `ENABLED`, or that drops the `either` branch whose await guards it.

Add the step to `ci/tla-ci.sh` after `run-u4b.sh`. Run `run-u7.sh` and `run-u4b.sh` locally,
each under `$SCRATCH/forklock` (it serializes the fork; never nest it inside another lock), and
delete their output once they pass. Do not run the full `tla-ci.sh`. The GitHub CI runs it on
the PR.

Add one row to the README table of USE additions for `oclIsEnabled()` and `units/u7-enabled/`
(the lead creates that folder at the close), and move U7 out of "What comes next".

## Where, overrides
- Worktree: `$SCRATCH/w-u7`, branch `u7-translator` (from origin/TLA+). Commit there. Do not push.
- Env: `source $SCRATCH/s3env.sh`. `USE_FORK` is the fork's `TLA+` b2e2bc0 with U7, already built. Do not
  change its sources. `use -nogui -nr` reads stdin, so close it.
- Keep each file's line endings, and write new files with LF.
- If a hook blocks a commit message in Bash, write it to a file and use `git commit -F`.
- If you stop at your budget, commit what passes and report what is left, step by step.

Report under 300 words: each step with its command and exit code, and every bug found and not
fixed, one line each.

Budget: $4.5
