# U9c fix: a non-process step under `refines atomic`

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/w-u9c/.claude/skills/use-mode/briefs/brief-tla-translator.md`.
`$SCRATCH` is `$SCRATCH`.
The unit brief is `$SCRATCH/u9c/brief-translator-u9c.md`. The unit is already done on branch
`u9c-translator` (commit dd5aa64, pushed as PR kapp667/use4llm-plugins#205). You fix one finding
of the closing TLA+ check with the smallest change (pstack Laziness Protocol). Do nothing else.

## The finding (proved by the checker, wrong-silently)
`TlaOpsCommand.java` near lines 94-96 copies `abs.steps` from the model's settings. Under the
native clause `refines atomic`, a non-process `@tla(step="call")` operation, and also a `new` or
`new call` step, therefore becomes an action of `UseOpsAtomic!Next`. A process step whose mapped
effect equals that operation's effect then passes `PROPERTY Refines`, while USE refuses it. USE's
atomic reading is "some process body run atomically" only, and USE checks nothing outside `step`.
Toy: `$SCRATCH/u9c/review-1/p1/bump.use`. Its process body is `label A: n := n+1; label B: n := n+1`,
and it has a non-process `@tla(step="call") bump()` doing `n := n+1`. Today: `tlaops` translates it
with 0 refused, and TLC prints `No error has been found`. USE refuses `step Inc1` with
`Error: Step of Inc1 does not refine atomic: ...`.

## Do
1. Under the model's `refines atomic` clause, refuse with a message every settings step that is not
   a process operation: a non-process `call` step, a `new` step and a `new call` step. The message
   names the operation and says that the refinement covers process steps only.
2. Add the `bump` toy to `analysis/phase-s/run-u9c.sh`, asserting the refusal message. The assertion
   must fail on dd5aa64 (show it once) and pass after the fix.
3. Rerun `run-u9c.sh`, `run-u9b.sh` and `run-g1.sh`, each under `flock $SCRATCH/fork.lock`. All
   exit 0. Delete their output folders once they pass.
4. One commit on `u9c-translator`, ending with only
   `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Append one 8-field D2 row to
   `tla-protocol-log.tsv`. Do not push.

Env: `source $SCRATCH/s3env.sh`. Keep line endings. If a run script patches a line that a Java file
now holds twice, rename your copy.

Report: each step with its command and exit code, and the commit.

Budget: $2
