# Translator unit U2: model constants and `assume` to TLA+ `CONSTANT` and `ASSUME`

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/d4/brief-phase1.md`
(the shared rules of the translator units: goal, where, checks, done, report).

## What is new
USE now has model constants and assumptions (fork branch `TLA+`, in `USE_FORK`, already built
there: do not rebuild it). Spec with exact syntax and semantics:
`$SCRATCH/u2/evidence/spec-constants.md`.
In short: `constants N : Integer, K : Set(Integer)` and `assume Name: expr` at the model's top
level; the shell command `constants N = 3, K = Set{1,2}` gives the values; a false assume is
refused by name; constants cannot be assigned.

## Your unit
Roadmap section `### U2 Constants and assume`. Rows `CONSTANT declaration` and `ASSUME on
constants` of the TSV: replace their `noform:` probes with real probe models under
`analysis/tla-inventory/probes/`, make them flip to `generated`, and set `use_evaluates` to `yes`
with the fork commit as evidence. Tick the U2 boxes with evidence.

## The change
The translator writes `CONSTANT N, K` and `ASSUME Name == expr` (or `ASSUME expr` with the name
in a comment, whichever SANY accepts), uses the constants in expressions as plain names, and puts
the values in the `.cfg` (`N = 3`, `K = {1, 2}`). Where do the values come from: say in the
report, and pick the simplest source that keeps the spec generated, never hand-written (for
example the `constants` line of the command file the translator already reads, or an annotation).
A constant of a type the cfg cannot hold must be refused with a message, never dropped.

## Checks (in addition to the shared ones)
Script `analysis/phase-s/run-u2.sh <out>`, with a hand-written judge in `analysis/phase-s/u2/`:
- values that satisfy every assume: TLC starts, its verdict on an invariant that uses N and K
  agrees with USE's `check` on the same values;
- values that break an assume: TLC reports the assumption false, and USE refuses the
  `constants` command naming the same assume;
- broken variant (the translator drops the `ASSUME`, built by patching a copy of the source in
  the out dir): TLC misses the false assumption, so the judge fails it.

## Where, overrides
- Worktree: `$SCRATCH/w-u2`,
  branch `u2-translator` (from plugins `TLA+`). Commit there; do not push.
- `USE_FORK` = `$SCRATCH/tla-use`
  is shared: another agent reads it. Do not change it. Add your `run-u2.sh` to the list of steps
  in `prototypes/use-to-tla/ci/tla-ci.sh`.

Budget: $1.6
