# Translator unit U9a: PlusCal `process` from a USE process class

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/w-u9a/.claude/skills/use-mode/briefs/brief-tla-translator.md`
(the shared rules of the translator units). `$SCRATCH` is
`$SCRATCH`.
The closest precedents: `prototypes/use-to-tla/units/u8-await/` and `units/review-1/` (briefs and
evidence), `analysis/phase-s/run-u8.sh` and its judges, and today's annotation form of callers
in `analysis/phase-g/` (`run-g1.sh`, `Transfer.tla`) with `Settings.java` and `Ops.java`.

## What is new
USE now has processes (fork branch `TLA+` 78aaef1, built in `USE_FORK`). A class with one
operation marked `process run()` (or `fair process`, `fair+ process`) is a process set: each
instance is one process, `self` is the instance, its `declare` variables are its own frame, and the
shell command `step p` runs one PlusCal step of `p`, label to label, a false `await` stopping it
and an `await` that holds run through. Spec with the semantics, the claims and the PlusCal probes
the spec writer measured (`probes/Race.tla` 13 states, `Locked.tla` 17, `Stuck.tla` deadlock,
`Loop.tla` and `LoopUnfair.tla` for fairness): `$SCRATCH/u9a/evidence/spec-u9a.md`.
The verification skill `verify-process` in the fork proves that USE reaches exactly the TLC states
of `Race.tla` and `Locked.tla`.

## Your unit
Roadmap section `### U9`, the `PlusCal process` and `PlusCal fair process` rows only: U9 is split
in three, and `procedure/call/return` (U9b) and `INSTANCE ... WITH` (U9c) are out. Make the
translator write a multiprocess spec from the native declaration, with no settings line:
- `ProcSet` is the instances of the process class in the initial state, fixed as PlusCal's process
  set is. An instance created later is not a process of the spec: refuse a model whose
  operations can create an instance of a process class, with a message (issue use4llm#35 tracks
  the USE side).
- `pc` and each `declare` variable are functions of the process; each label segment is an action
  with `self`; `Next == \E self \in ProcSet : ...`. A step follows the same rules as USE's: label to
  label, a labelled `while` turn per step, `goto`, a false `await` stops, one that holds runs
  through (U8 and review-1 already do this for one call; reuse `Split`).
- `fair process` gives `WF_vars` and `fair+ process` gives `SF_vars` per process, as PlusCal does.
- Whatever the translator cannot place is refused with a message; never drop a construct.
Tick the roadmap boxes of these two rows and the protocol's U9a box only with their evidence, and
flip the inventory rows with a note. Append first the two rows of `$SCRATCH/u9a/lead-log-rows.tsv`
to `tla-protocol-log.tsv` as they are, then one 8-field row per decision of yours.

## Checks (in addition to the shared ones)
Script `analysis/phase-s/run-u9a.sh <out>`. Judges in `analysis/phase-s/u9a/`: the spec's PlusCal
probes `Race`, `Locked` and `Loop`, translated with `pcal.trans`, as hand-written judges. Assert:
- USE (every schedule of `step` commands up to a bound that covers every judge state, in as few
  USE runs as possible), the generated spec and the judge reach the same states, projected onto
  the same variables, with pc and locals per process kept in the projection;
- the race reaches the lost update in all three, and the locked version never does;
- `Loop` with `fair process` satisfies `<>(\A p : pc[p] = "Done")` on the generated spec and
  without `fair` violates it, as on the judge;
- broken variants built in the out dir, each failing the comparison or the property: locals
  shared between processes, a label that does not end a step, and fairness dropped.
Add the step to `ci/tla-ci.sh` after `run-u8.sh` and run the whole `tla-ci.sh` once at the end, in
the background (about 14 minutes), deleting each step's output folder once it passes: the disk is
small. `run-g1.sh` (the annotation form) must still pass unchanged.

## Where, overrides
- Worktree: `$SCRATCH/w-u9a`, branch `u9a-translator` (from origin/TLA+ 7d58609). Commit there;
  do not push.
- Env: `source $SCRATCH/s3env.sh`. `USE_FORK` is at fork `TLA+` 78aaef1 and built; do not change
  its sources. `use -nogui -nr` reads stdin: close it.
- Keep each file's line endings, and new files LF.

Budget: $6
