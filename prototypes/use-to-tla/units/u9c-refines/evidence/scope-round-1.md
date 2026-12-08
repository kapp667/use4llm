# Scope: unit U9c

Checkout: `$SCRATCH/w-u9c`,
branch `u9c-translator`, commit `dd5aa64` (the unit is `git diff 723e4bd dd5aa64`).
The USE side is in the fork checkout `$USE_FORK` at 5220e38, the same code as fork `TLA+` e85ddb4
(the clause `refines atomic` with `map C::a = ...`, checked on each `step p`; its
`.claude/skills/verify-process/` and `features/process.md` show what USE does).
Env: `source $SCRATCH/s3env.sh`.
Your scratch folder: `$SCRATCH/u9c/review-1/`.
Wrap any run of a `run-*.sh` script in
`flock $SCRATCH/fork.lock`.

## What the unit claims
1. From `refines atomic` and its maps, with no settings line, the translator writes
   `UseOpsAtomic.tla`, where each process body is one step and an await is a guard, and
   `UseOps.tla` with `AbsMapped` (the concrete state through the maps),
   `Atomic == INSTANCE UseOpsAtomic WITH st <- AbsMapped`, `Refines == Atomic!Spec` and
   `PROPERTY Refines` in the cfg.
2. The `Init` of the atomic module is the concrete initial state with the maps applied.
3. The clause together with `@tla(refines)`, a labelled operation named by a calls line, and a
   procedure under `refines atomic` are refused with a message. The annotation form is unchanged.
4. `run-u9c.sh` shows that TLC on the generated pair and on the judges (`u9c/`) gives the same
   verdict for the right map, the wrong map and the race, that USE refuses exactly the steps the
   judge refuses on the same schedules, and that two broken variants (map dropped, atomic `Next`
   that allows any step) change a verdict.

Known and tracked, do not report again: use4llm issues 35 to 41, plugins issues 198 to 204.
