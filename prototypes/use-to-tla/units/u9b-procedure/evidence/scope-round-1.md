# Scope: unit U9b

Checkout: `$SCRATCH/w-u9b`,
branch `u9b-translator`, commit `3cdf991` (the unit is `git diff a539381 3cdf991`).
The USE side is in the fork checkout `$USE_FORK` at fork `TLA+` f8e9f7c (procedure calls inside a
process step; its `.claude/skills/verify-process/` and `features/process.md` show what USE does).
Env: `source $SCRATCH/s3env.sh`.
Your scratch folder: `$SCRATCH/u9b/review-1/`.
Wrap any run of a `run-*.sh` script in
`flock $SCRATCH/fork.lock`
(a full CI run holds it for about 15 minutes now; run SANY and TLC on copies meanwhile).

## What the unit claims
1. Inside a process step, a call to an operation whose body holds a label translates to a PlusCal
   procedure call: a per-process `stack` of records (return pc, procedure), one frame per
   procedure and process held in variables (recursion is refused, so one frame is exact), `pc`
   moves to the procedure's first label, the procedure's labels are actions with `self`, and the end of
   the body returns, the caller running on to its next step end in the same action.
2. A call to an operation with no label still runs whole inside the step, as in U9a.
3. Recursion, a procedure with a result type, a procedure whose body does not start with a label,
   and a procedure call that labelling rules 18 or 19 do not allow (checked statically, on every
   call statement) are refused with a message.
4. `run-u9b.sh` compares USE, the generated spec and the hand-written PlusCal judges (`u9b/`,
   from the probes `Proc` and `ProcRace`), checks the lost update in `ProcRace` and its absence
   in `Proc`, and each broken variant (callee inline, one shared stack, a return that does not
   run the caller on) fails.

Known and tracked, do not report again: use4llm issues 35 to 40, plugins issues 198 to 200.
