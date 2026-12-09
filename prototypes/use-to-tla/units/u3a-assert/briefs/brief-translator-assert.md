# Translator unit U3a: SOIL `assert` to PlusCal `assert` and TLC `Assert`

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/d4/brief-phase1.md`
(the shared rules of the translator units: goal, where, checks, done, report).

## What is new
USE now has the SOIL statement `assert cond [, 'msg']` (fork branch `TLA+`, commit 1933996, in
`USE_FORK`). Its spec, with the exact semantics and error texts:
`$SCRATCH/u3/evidence/spec-assert.md`.
In short: a true condition does nothing; a false or undefined condition fails the call, undoes the
whole shell command and prints `Assertion ... is false.` (or `is undefined.`), with the message
on a second line.

## Your unit
Roadmap section `### U3 Assert and goto`, the `assert` half only (`goto` is a later unit; leave
its row and box alone). Rows `TLC Print and Assert` and `PlusCal assert` of the TSV, probe
`noform:assert`: replace it with a real probe model under `analysis/tla-inventory/probes/` and
make it flip to `generated`; set `use_evaluates` to `yes` with the commit as evidence.

## The change
The translator (`MStatementVisitor` default skips `MAssertStatement`, so today it is silently
dropped: check that first and say so in the report) must:
- in a PlusCal body (labelled operations, Split), write `assert P;` with `P` the translated
  condition;
- in a plain TLA+ action, write `Assert(P, "msg")` as a conjunct (EXTENDS TLC), with the USE
  message or a message naming the condition;
- refuse with a message any assert it cannot translate. Never drop one.
An undefined condition fails in USE: say in the report how the generated spec treats it.

## Checks (in addition to the shared ones)
Script `analysis/phase-s/run-u3a.sh <out>`. The hand-written judge in `analysis/phase-s/u3a/`
is a PlusCal spec with an `assert`. Assert these verdicts:
- a model whose assert holds on every reachable state: TLC finds no error, USE's run passes;
- a model whose assert fails on a reachable state: TLC reports an `Assert`/assertion failure and
  its trace reaches the same call USE stops on (USE prints the assertion error there);
- the broken variant (the translator drops the assert, built by patching a copy of the source
  in the out dir) makes TLC miss the failure, so the judge fails it.

## Where, overrides
- Worktree: `$SCRATCH/w-u3`,
  branch `u3a-translator` (from `TLA+` a310c79). Commit there; do not push.
- `USE_FORK` is at 1933996 and is shared: another agent may be building it. Do not change it;
  wrap every build and every regression run in the flock of the shared brief.
