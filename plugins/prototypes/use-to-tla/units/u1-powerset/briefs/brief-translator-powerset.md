# Translator unit U1: OCL `Set(T)->powerset()` to TLA+ `SUBSET`

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/d4/brief-phase1.md`
(the shared rules of the translator units: goal, where, checks, done, report).

## What is new
USE now has `Set(T)->powerset() : Set(Set(T))` (fork branch `TLA+`, merge a8b1021, in
`USE_FORK`). Spec with exact semantics:
`$SCRATCH/u1/evidence/spec-powerset.md`.
USE refuses a receiver of more than 16 elements with an explicit error; TLC has no such limit.

## Your unit
Roadmap section `### U1 SUBSET`. Row `SUBSET (powerset)` of the TSV, probe `noform:powerset`:
replace it with a real probe under `analysis/tla-inventory/probes/`, make it flip to
`generated`, and set `use_evaluates` to `yes` with the merge commit as evidence. Tick the U1
boxes with evidence.

## The change
The translator writes `SUBSET e` for `e->powerset()`. Say in the report how the 16-element
limit of USE is handled: the generated spec must not give TLC a verdict USE would refuse to
give; if it can, refuse with a message or bound it, and show which.

## Checks (in addition to the shared ones)
Script `analysis/phase-s/run-u1.sh <out>`, with a hand-written judge in `analysis/phase-s/u1/`:
`\E s \in SUBSET S : P(s)` and `Cardinality(SUBSET S) = 2^Cardinality(S)` in TLC agree with USE's
`S->powerset()->exists(s | P(s))` and `->size()` on the same S. Broken variant: a translator
that drops the empty set (for example `SUBSET e \ {{}}`), built by patching a copy of the
source in the out dir, fails the judge.

## Where, overrides
- Worktree: `$SCRATCH/w-u1`,
  branch `u1-translator` (from `TLA+`). Commit there; do not push.
- `USE_FORK` is shared and another agent may be building it: do not change it; wrap every
  build and regression run in the flock of the shared brief. The repo now also has
  `prototypes/use-to-tla/ci/tla-ci.sh`: add your `run-u1.sh` to its list of steps.
