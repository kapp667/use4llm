# Scope: unit U4a

Checkout: `$SCRATCH/w-u4a`,
branch `u4a-translator`, commit `ce44734` (the unit is `git diff 0b5a3a8 ce44734`).
The USE side is in the fork checkout `$SCRATCH/use-u4a`
at b269e5b, the same code as fork `TLA+` a3138cc: the SOIL statements `either S1 | S2 end` and
`with v in S do T end` inside a process step, with the shell command `step p n m ...`. Its
`.claude/skills/verify-process/` and `.claude/skills/verify-use/features/process.md` show what USE does.
Env: `source $SCRATCH/s3env.sh`,
then `export USE_FORK=$SCRATCH/use-u4a`.
Your scratch folder: `$SCRATCH/u4a/review-1/`.
Wrap any run of a `run-*.sh` script in
`flock $SCRATCH/fork.lock`.

## What the unit claims
1. In a process step, the translator writes `either` as the union of one set of end
   configurations per branch, and `with v in S do T end` as the union over `e \in S` of the body's
   set with `v` bound to `e`. A false `await` in a branch, or an empty or undefined `S`, gives
   `Fail`. The step action takes some non-`Fail` configuration. This means PlusCal's `either` and
   `with`.
2. Step bodies without `either` or `with` are written as before.
3. A label or `goto` inside a branch or a `with` body, and `either` or `with` outside a process
   step (init operation, inlined call, operation with a result), are refused with a message.
4. `run-u4a.sh` shows that USE, the generated spec and the judge `u4a/Choice.tla` reach the same
   states: 7 with `Choice.cfg` and 3 with `ChoiceOne.cfg`. It also shows that two broken
   translators, one dropping an `either` branch and one reducing `with` to its first element,
   change the count.

Known and tracked, do not report again: use4llm issues 35 to 45, plugins issues 198 to 211.
