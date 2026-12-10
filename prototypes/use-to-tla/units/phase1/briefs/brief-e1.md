# Unit E1: fairness and temporal properties, written in the USE model

## Goal
The USE to TLA+ prototype aims to show that a transformed USE model can carry all the
information a TLA+ spec needs, so the spec is generated from USE and never written by hand. The
transformed USE (the fork) is the reference; a hand-written TLA+ spec is the independent judge.
Today the matrix `analysis/coverage.tsv` scores notions 10 (fairness) and 11 (temporal
properties) at 0 of 4. This unit takes both to 4 of 4 on one probe.

## Where
- Worktree (branch `TLA+` of use4llm-plugins, push guard active):
  `$P = $SCRATCH/proto-report`
- Code: `$P/prototypes/use-to-tla/translator/plugin/src/org/tzi/use/plugin/tla/` (`Ops.java`
  writes `Spec`, the checks and the cfg).
- Design notes: `analysis/gaps.md` sections 10 and 11; `analysis/coverage.md`.
- Prior runs to keep passing: `analysis/phase-d/run-d3.sh` (it runs run-d2.sh), `run-d4a.sh`,
  `run-d4b.sh`.
- Env: `USE_FORK=$SCRATCH/tla-use`
  `USE_RELEASE=$SCRATCH/interrogate/adv-3/dl/use/use-7.5.0`
  `TLA2TOOLS=$SCRATCH/interrogate/adv-3/dl/tla/tla2tools.jar`

Do not change the USE fork. Do not touch `translator/scripts/results-diff.py`,
`TLA-PROTOCOL.md`, `tla-protocol-log.tsv` or `analysis/coverage.*`: the lead does.

## Notation (decided by the lead; report if it cannot work)
No grammar change in this unit. USE must keep giving the same answers on the model, so a
temporal property must never be an `inv` (USE's `check` would judge it in every state).
- **Fairness:** `@tla(fair="weak")` or `@tla(fair="strong")` on an operation. `Spec` gets
  `WF_vars(...)` or `SF_vars(...)` of that operation's action, over every object and argument.
- **Temporal properties:** a Boolean query operation of a class (an OCL body, which USE
  type-checks) carries `@tla(always)`, `@tla(eventually)`, `@tla(infinitelyOften)` or
  `@tla(leadsTo="otherQuery")`. The property holds for every object of the class:
  `\A o : [](q(o))`, `<>(q(o))`, `[]<>(q(o))`, `q(o) ~> p(o)`. Each becomes a `PROPERTY` in the
  cfg. An unknown key or a non-Boolean or parameterised query is refused in `ops.tsv` with a
  message, never silently dropped.
If the object set changes over the run (create, destroy), say how the quantifier is bounded and
whether the property stays sound; refuse what is not sound.

## Probe and checks
A small counter model in `analysis/phase-e/` (for example `inc` while `n < 2`, with a query
`isTwo` marked `@tla(eventually)` and a query pair for `leadsTo`), and a hand-written TLA+ spec
of the same counter, with and without `WF`. `analysis/phase-e/run-e1.sh <out dir>` reruns from
scratch and prints:
1. Without `@tla(fair)`: TLC reports the `eventually` property violated, with a stuttering
   (or lasso) trace. The hand spec without fairness gives the same verdict.
2. With `@tla(fair="weak")`: TLC finds no error, with the distinct-state count; the hand spec
   with `WF` agrees, with the same count.
3. `leadsTo` gives the same pair of verdicts, generated and hand-written.
4. A control: a property that is false even under fairness (for example `eventually` of a
   value never reached) is reported violated with fairness on.
5. The fork's USE loads the annotated model and `check` prints no failure and no error, so the
   annotations do not change USE's answers.
6. `run-d3.sh`, `run-d4a.sh` and `run-d4b.sh` still give their numbers, and a model with none
   of the new annotations gives byte-identical `UseOps.tla` and `UseOps.cfg` to before.

## Done
`run-e1.sh` exits 0 and asserts each verdict (exit 1 when one is missing). One commit on `TLA+`
(do not push), message in idiomatic software-engineering English ending with only
`Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. No local paths, session links or
personal data in committed files. Keep each file's line endings. Add `analysis/phase-e.md` with
the notation, the measured numbers and the soundness limits.

## Report
Each step with its command and exit code; the numbers of checks 1 to 6; the commit hash and
`git show --stat`; every bug found and not fixed, one line each.
