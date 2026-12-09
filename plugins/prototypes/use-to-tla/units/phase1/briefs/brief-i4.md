# Unit I4: split the TLA+ inventory by who judges each construct

## Goal
The owner's goal: a USE language that contains TLA+'s modeling subset, so a TLA+ spec at the
full modeling power of TLA+ and PlusCal is compiled from a USE model. The owner's direction
for the measure: separate what TLA+ asks USE's own checker to make conform from what only
TLA+ (TLC) can judge. The ModelValidator already validates what is its responsibility and is
not part of this measure. Today `coverage.py` gives an annotation 0.5, which penalises
constructs that USE has no reason to judge (fairness, temporal properties over infinite
behaviours), and does not ask whether USE evaluates the constructs it should.

## Where
- Worktree (branch `TLA+`, push guard active):
  `$SCRATCH/proto-report`
- `prototypes/use-to-tla/analysis/tla-inventory/tla-inventory.tsv` (91 rows, with I2's
  `tla_today` settled by runs), `coverage.py`, `probe_check.py`, `analysis/tla-inventory.md`,
  `analysis/roadmap.md`.
Write only these files (and the roadmap's score lines). Do not change the translator or the
fork. Do not rerun probes: this unit reclassifies and rescores from committed evidence.

## The data shape
Add a column `judge` to every in-scope row:
- `use`: a property of one state or one step that USE's checker must evaluate when it runs the
  model (an OCL value or operator, an invariant, a pre or postcondition, `assert`, `assume` on
  constants, `Init`, what a step does: `await` blocks a step, `either`/`with` choose one).
- `tlc`: a property only exhaustive exploration or infinite behaviours can judge (fairness,
  `[]`, `<>`, `~>`, `ENABLED` where it is used in a temporal formula, `\EE`, refinement of
  behaviours, symmetry, state constraints, `VIEW`, deadlock checking).
- `both`: USE runs one behaviour and must agree with TLC on it, TLC explores all (labels and
  interleaving, processes, refinement mapping evaluated on a state).
Give the reason in a short `judge_note` when the choice is not obvious.

Then add a column `use_evaluates` (`yes`, `no`, or `n/a` when `judge` is `tlc`), from committed
evidence: the USE grammar and evaluator for native constructs, `analysis/phase-*.md` for what
USE runs (for example the `label` statement since D1). Cite file and line, or the phase note.

## The score
Change `coverage.py` to print, instead of one score:
1. **TLA+ side**: for every in-scope row, written in the model (native, or annotation: an
   annotation now counts as fully written when `judge` is `tlc`) and `tla_today = generated`.
2. **USE checker side**: for rows with `judge` in `use` or `both`, `use_evaluates = yes`.
3. A row is complete when both sides it needs hold. Print the count of complete rows out of the
   in-scope rows, and the lists of rows missing each side.
Keep I2's two old scores as a last line, labelled as superseded. Update `probe_check.py` only if
it breaks. Update `tla-inventory.md` (the scores and a short "who judges what" section) and the
score lines of `roadmap.md`: for each unit, say which side it closes.

## Done
`coverage.py` and `probe_check.py` exit 0. One commit on `TLA+` (do not push), message in
idiomatic software-engineering English ending with only
`Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`. LF, no local paths.

## Report
The three counts, the rows in each `judge` class (names only), the rows where USE should
evaluate but does not, the commit hash and `git show --stat`.
