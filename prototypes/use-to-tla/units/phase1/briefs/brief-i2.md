# Unit I2: challenge the TLA+ inventory, and score what the translator really produces

## Goal
The owner's goal: a USE language that contains TLA+'s modeling subset, so a TLA+ spec at the
full modeling power of TLA+ and PlusCal is compiled from a USE model. Unit I1 inventoried 91
modeling constructs from tla2tools.jar against USE (commit 3117330,
`prototypes/use-to-tla/analysis/tla-inventory.md` and `analysis/tla-inventory/`), and scored
60.5 of 81. I1 itself says the score overstates USE: a construct counts 1 when USE has it
natively even if the translator refuses it (tuples, records, Cartesian product, SortSeq,
SubSeq, procedure calls, macros). Your job is adversarial: break the inventory's claims with
runs, and fix the measure.

## Where
- Worktree (branch `TLA+`, push guard active):
  `$P = $SCRATCH/proto-report`
- Translator build and run: see `analysis/phase-e/run-e2.sh` (USE home from the fork,
  `translator/build.sh`, `tlaops <model> <out>` with `@tla` annotations, TLC).
- Env: `USE_FORK=$SCRATCH/tla-use`
  `USE_RELEASE=$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0`
  `TLA2TOOLS=$SCRATCH/interrogate/adv-3/dl/tla/tla2tools.jar`

Write only under `analysis/tla-inventory/` and `analysis/tla-inventory.md`. Do not change the
translator or the fork.

## Steps
1. Add a column `tla_today` to `tla-inventory.tsv`: what `tlaops` actually produces for that
   construct today, settled by a run, not by reading: `generated` (a probe model using it
   translates with 0 refusals and TLC parses the spec), `refused` (with the refusal message),
   or `no-form` (USE cannot write it). Write one tiny probe model per construct group (not per
   row: group the expression rows into a few models) under `analysis/tla-inventory/probes/`,
   and a script `analysis/tla-inventory/probe.sh <out dir>` that runs them all and writes the
   column's evidence.
2. Change `coverage.py` so the score counts `tla_today`: generated = 1, annotation-generated =
   0.5, refused or no-form = 0. Keep I1's `use_today` score as a second line, labelled as what
   USE can write, not what reaches TLA+.
3. Check every `native` and `translated` citation (file:line) of I1 against the files; list each
   wrong one, and correct the row.
4. Update `tla-inventory.md`: the two scores, and the corrected top-ten of constructs with no
   form or refused, ranked by modeling value.

## Done
`probe.sh` and `coverage.py` exit 0. One commit on `TLA+` (do not push), message in idiomatic
software-engineering English ending with only
`Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`. LF, no local paths.

## Report
Both scores; each wrong citation, one line; rows whose status changed after a run, one line
each; the commit hash and `git show --stat`.
