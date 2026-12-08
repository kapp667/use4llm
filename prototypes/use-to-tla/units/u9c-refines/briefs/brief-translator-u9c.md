# Translator unit U9c: `INSTANCE ... WITH` from USE's native refinement map

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/w-u9c/.claude/skills/use-mode/briefs/brief-tla-translator.md`
(the shared rules of the translator units). `$SCRATCH` is
`$SCRATCH`.
The closest precedents: `prototypes/use-to-tla/units/u9a-process/` and `units/u9b-procedure/`
(briefs, evidence), `analysis/phase-s/run-u9a.sh` and `run-u9b.sh`, and the annotation form of
refinement, `@tla(refines="atomic")` (`Settings.java` near line 273, `Ops.java` near line 388,
probe `ann3:birth_write`, `analysis/phase-g/run-g1.sh`). Read the `tla-reference` playbooks
`.claude/skills/tla-reference/playbooks/tla.md` and `tlc.md` on `INSTANCE`, `WITH` and checking a
refinement as a `PROPERTY`.

## What is new
USE now has a native refinement map (fork PR kapp667/use4llm#42, built in `USE_FORK` at 5220e38).
A model-level clause `refines atomic`, then `map C::a = <OCL, self : C>` lines, declares that the
labelled reading of the model's processes refines their atomic reading, where some process runs
its whole body as one step. On every `step p`, USE accepts the step only if the mapped state
stays the same or equals what some process body gives when run atomically; otherwise it prints an
explicit error and undoes the step. The spec, claims and measured TLA+ probes:
`$SCRATCH/u9c/evidence/spec-u9c.md`, section 2 for the semantics and section 5 for what the
translator must write. Probes in `$SCRATCH/u9c/evidence/probes/`: `LockedRight.tla` with
`LockedAtomic.tla` (TLC: no error, 17 states), `LockedWrong.tla` (refinement violated at the
first acquire), `RaceRefines.tla` with `RaceAtomic.tla` (violated at the lost-update write). USE
toys and command files: `$SCRATCH/u9c/evidence/claims/`.

## Your unit
Roadmap section `### U9`, the `INSTANCE ... WITH` row, both sides. Thinnest slice:
- From `refines atomic` and its maps, with no settings line, write the module pair of spec
  section 5: the U9a or U9b spec plus `Abs == INSTANCE <Name>Atomic WITH ...` and
  `Refines == Abs!Spec`, the cfg with `PROPERTY Refines`, and `<Name>Atomic.tla`, generated from
  the same model, where `Next == \E q \in <process set> : Run(q)` runs each process body as one
  action. Never write either module by hand.
- The annotation form keeps working unchanged (`run-g1.sh` must pass).
- Refuse with a message what the slice does not place. Never drop a construct.
Tick the roadmap box of this row and the protocol's U9c box only with their evidence, and flip the
inventory row with a note. Append first the row of `$SCRATCH/u9c/lead-log-rows.tsv` to
`tla-protocol-log.tsv` as it is, then one 8-field row per decision of yours.

## Checks (in addition to the shared ones)
Script `analysis/phase-s/run-u9c.sh <out>`, judges in `analysis/phase-s/u9c/`: the spec's probes as
hand-written judges. Assert:
- for the locked toy with the right map, TLC on the generated pair finds no error, and USE keeps
  every step of every schedule up to a bound that covers the judge's states;
- for the wrong map and for the race, TLC reports the refinement violated, and the last step of
  TLC's trace is a step that USE refuses with its error; on the same schedules USE refuses
  exactly the steps whose mapped change TLC rejects, as in the judges;
- broken variants built in the out dir, each changing a verdict: the map `free <- TRUE` dropped
  (the locked verdict becomes the wrong-map one), and an atomic module whose `Next` lets any
  variable change (the race no longer violates).
Add the step to `ci/tla-ci.sh` after `run-u9b.sh`. Run `run-u9c.sh`, `run-u9b.sh`, `run-u9a.sh` and
`run-g1.sh` locally, each under `flock $SCRATCH/fork.lock`, and delete their output once they pass.
Do not run the full `tla-ci.sh`: the GitHub CI runs it on the PR.

## Where, overrides
- Worktree: `$SCRATCH/w-u9c`, branch `u9c-translator` (from origin/TLA+ 723e4bd). Commit there;
  do not push.
- Env: `source $SCRATCH/s3env.sh`. `USE_FORK` is at the U9c fork head 5220e38 and built; do not
  change its sources. `use -nogui -nr` reads stdin: close it.
- Keep each file's line endings, and new files LF. If a run script patches a line that a Java file
  now holds twice, rename your copy (this happened twice in U9b).
- If you stop at your budget, commit what passes and report what is left, step by step.

Budget: $7
