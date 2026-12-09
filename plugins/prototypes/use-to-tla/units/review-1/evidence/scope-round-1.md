# Scope: unit review-1, round 1

Checkout: `$SCRATCH/w-rv1`,
branch `fix-review-1`, commit `a1e233e` (the unit is `git diff cb3bc36 a1e233e`).
Env: `source $SCRATCH/s3env.sh`.
Your scratch folder: `$SCRATCH/rv1/review-1/`.
Wrap any run of a `run-*.sh` script in
`flock $SCRATCH/fork.lock`.

## The level to judge at
The work is a prototype in the sense of pstack's Prototype playbook
(`$PSTACK/skills/poteto-mode/playbooks/prototype.md`):
it exists to decide one hypothesis, whether a TLA+ spec generated from a USE model means what the
transformed USE does. Code quality, structure and style of the translator do not matter. A
finding blocks the unit only when it is a TLA+ conformance weakness that could make that
decision wrong: a generated spec or TLC configuration whose meaning differs from USE with no
refusal, a judge that is not faithful TLA+ or PlusCal, or a check that cannot fail on the defect
it claims to catch. A refusal with a message of a construct the unit does not cover is correct.

## What the unit claims
1. The translator refuses a `VIEW` when the model also has an invariant, multiplicity or
   postcondition check (`Ops.java`).
2. A call runs through an `await` whose condition holds, with no state in between; only a false
   await stops the call there, for the labels the translator invents (`Split.java`). An
   unlabelled `while` whose body holds an `await` is refused.
3. The U8 judges (`analysis/phase-s/u8/`) model that rule in PlusCal, and `u8/project.py`
   compares every state.
4. `run-s5.sh` step 3 fails on a judge whose tick adds 7, and `s1/Judge.tla` no longer depends on
   TLC's Java override of `SortSeq`.
5. The playbook changes in `pluscal.md` rule 2 and `tlc.md` rule 13 are true on the pinned jar.

Known and tracked, do not report again: an author label before an `await` still makes a step
boundary (issue 198); a view next to `CHECK_DEADLOCK` may hide a deadlock (issue 199).

## Report footer
End the report with two lines: `BLOCKING: <n>` (the number of proved findings that block under
the level above) and `VERDICT: PASS` or `VERDICT: REDO`.
