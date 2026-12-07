# Scope: unit U9a, round 1

Checkout: `$SCRATCH/w-u9a`,
branch `u9a-translator`, commit `adf7c18` (the unit is `git diff 7d58609 adf7c18`).
The USE side is in the fork checkout `$USE_FORK` at fork `TLA+` 207d08b (process operations and
the shell command `step p`; its `.claude/skills/verify-process/` shows what USE does).
Env: `source $SCRATCH/s3env.sh`.
Your scratch folder: `$SCRATCH/u9a/review-1/`.
Wrap any run of a `run-*.sh` script in
`flock $SCRATCH/fork.lock`
(a full CI run may hold it for up to 15 minutes; run SANY and TLC on copies meanwhile).

## The level to judge at
The work is a prototype in the sense of pstack's Prototype playbook
(`$PSTACK/skills/poteto-mode/playbooks/prototype.md`):
it exists to decide one hypothesis, whether a TLA+ spec generated from a USE model means what the
transformed USE does. Code quality, structure and style of the translator do not matter. A
finding blocks the unit only when it is a TLA+ conformance weakness that could make that
decision wrong: a generated spec or TLC configuration whose meaning differs from USE or from
PlusCal process semantics with no refusal, a judge that is not faithful TLA+ or PlusCal, or a
check that cannot fail on the defect it claims to catch. A refusal with a message of a construct
the unit does not cover is correct.

## What the unit claims
1. A USE class with a `process` operation translates to a multiprocess spec: `ProcSet_C` is the
   instances of C in the initial state, `pc` and each local are functions of the process, and
   `Next` is `\E self \in ProcSet_C : ...` over one action per label segment.
2. A step is label to label, one labelled `while` turn per step, `goto`, a false `await` stops
   and one that holds runs through, as in USE and PlusCal.
3. `fair process` gives weak fairness per process and `fair+ process` strong fairness, as
   PlusCal's `fair process` and `fair+ process`.
4. A model that can create an instance of a process class after Init, or that lacks the parts the
   translation needs, is refused with a message.
5. `run-u9a.sh` compares USE, the generated spec and the hand-written PlusCal judges (`u9a/`) on
   the race, locked and loop toys, checks the fairness property both ways, and each broken
   variant (shared locals, a label that does not end a step, fairness dropped) fails.

Known and tracked, do not report again: use4llm issues 35 to 38 (USE side of process creation
after the first step, `step on`, labelling rule 19 coverage, no test for a failing step), and
plugins issues 198 to 200.

## Report footer
End the report with two lines: `BLOCKING: <n>` (the number of proved findings that block under
the level above) and `VERDICT: PASS` or `VERDICT: REDO`.
