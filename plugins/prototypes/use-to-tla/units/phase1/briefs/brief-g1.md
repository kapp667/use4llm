# Unit G1: one concurrent model, written once in USE, judged by hand-written PlusCal

## Goal
The USE to TLA+ prototype aims to show that a transformed USE model can carry all the
information a TLA+ spec needs, so the spec is generated from USE alone and never written by
hand. Units D1 to E2 each showed one notion on a small probe. This unit shows them together on
one model a reader would recognise, with no settings file, and judges the generated spec with
a PlusCal spec written by hand from the same informal description.

## Where
- Worktree: `$SCRATCH/cov`
  (branch `tla-capstone`, from `TLA+` at 151cc6c). Commit there; do not push.
- Read first: `prototypes/use-to-tla/analysis/phase-d.md`, `phase-e.md` (E1 notation: fair,
  property, leadsTo; E2 mapping: every environment directive as `@tla(...)`), `phase-f.md`,
  and `analysis/phase-b/BirthPcal.tla` plus `analysis/phase-b/project.py` (how a hand PlusCal
  spec was compared with a generated one before: abstract states and projection).
- How to build and run: `analysis/phase-e/run-e2.sh` and `analysis/phase-d/run-d3.sh`
  (USE home from the fork, translator build, tlaops, TLC, replay of a trace in USE).
- Env: `USE_FORK=$SCRATCH/tla-use`
  `USE_RELEASE=$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0`
  `TLA2TOOLS=$SCRATCH/interrogate/adv-3/dl/tla/tla2tools.jar`

Write only under `prototypes/use-to-tla/analysis/phase-g/` and `analysis/phase-g.md`. Do not
change the translator, the fork, `TLA-PROTOCOL.md`, the log or `analysis/coverage.*`. When the
translator gets something wrong or refuses something it should handle, do not fix it: record
it, with the smallest repro, and work around it only if the workaround is honest and written
down.

## The model
Two accounts and a lock, and a `transfer(amount)` operation run by two concurrent callers
(`calls="2 reuse"`, so each caller keeps transferring). The body takes the lock at entry (its
precondition is the guard), debits in one labelled segment, credits in the next, and releases
the lock in the last. Annotations only, no settings file: pools, domains, steps, calls,
`fair="weak"`, an invariant `@tla(at="quiescent")` that the total is conserved, an always-true
invariant that the lock is held by at most one caller, and a temporal property that a started
transfer eventually completes (`leadsTo`). A second model, the same without the lock, is the
racy variant.

## Checks
`analysis/phase-g/run-g1.sh <out dir>`, from scratch, asserting each verdict:
1. Locked model: TLC finds no error on the invariants and the temporal property, with the
   distinct-state count. The hand PlusCal spec of the same design, translated with
   `pcal.trans`, gives the same verdicts. Compare state counts, or project both state graphs
   onto shared abstract states as phase B did and compare those; explain any difference
   state by state.
2. Racy model: TLC reports the conserved-total invariant violated (or the lock-free race you
   expect); the hand racy spec reports the same kind of violation; the generated trace
   replays in the fork's USE with every state equal.
3. Without `fair`: the temporal property is violated in both specs.
4. The fork's USE loads both models and `check` prints no failure on its initial state.

## Done
`run-g1.sh` exits 0. One commit, message in idiomatic software-engineering English ending
with only `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. LF, no local paths.
`analysis/phase-g.md` (under 80 lines): the model, what each annotation becomes, the numbers,
the differences from the hand spec, and every translator gap the model hit.

## Report
Each step with its command and exit code; the numbers of checks 1 to 4; the commit hash and
`git show --stat`; every translator bug or gap, one line each with its repro.
