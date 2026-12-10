# Translator fix, unit U7: a failing step under `ENABLED`

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/w-u7/.claude/skills/use-mode/briefs/brief-tla-translator.md`.
`$SCRATCH` is `$SCRATCH`.

## Why
A blind pass on U7 found a silent disagreement: a process step that fails without an await is
`Fail` in the generated spec, so TLA+ `ENABLED` is FALSE, while USE's `oclIsEnabled()` threw an
error. Findings: `$SCRATCH/u7b/evidence/review-round-1.md`, scripts in
`$SCRATCH/u7b/evidence/review-scripts/` (`fail.sh`, `ns.sh`). USE was changed (fork `TLA+`, U7b):
`oclIsEnabled()` now counts a failing, undone step as disabled, as the spec does. Spec of that
change: `$SCRATCH/u7b/evidence/spec-u7b.md`, with its PlusCal probe in `probes/` (5 states).

## Your task
The translator should need no change. Prove it: extend `analysis/phase-s/run-u7.sh` with the
failing variant (the reviewer's `lock.use` variant or the spec's `claims/fail.use`, copied into
`analysis/phase-s/u7/`), and assert that in every reachable state USE's `oclIsEnabled()` values
and TLC's `ENABLED` on the generated spec agree, and that each invariant's verdict agrees
(USE `check` versus TLC), with the judge's state count. If they disagree, fix the translator
with the smallest change and say so.

## Where
- Worktree `$SCRATCH/w-u7`, branch `u7-translator` (PR to `TLA+` open). Commit on top; do not push.
- `source $SCRATCH/s3env.sh`. `USE_FORK` is the fork's `TLA+` with U7b, already built.
  Run `forklock analysis/phase-s/run-u7.sh <out>`; never nest it. Delete its output once it passes.
- Append one 8-field row per decision to `tla-protocol-log.tsv`.

Report under 200 words: each step with its command and exit code, and every bug found and not
fixed, one line each.

Budget: $1.5
