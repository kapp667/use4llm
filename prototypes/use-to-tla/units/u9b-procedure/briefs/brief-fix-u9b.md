# U9b fix: a procedure call on an undefined receiver

Read first, in full, and follow it except where this file says otherwise:
`$SCRATCH/w-u9b/.claude/skills/use-mode/briefs/brief-tla-translator.md`.
`$SCRATCH` is `$SCRATCH`.
The unit brief is `$SCRATCH/u9b/brief-translator-u9b.md`; the unit is already done on branch
`u9b-translator` (commits 2f62836, 3cdf991). You fix one finding of the closing TLA+ check, with
the smallest change (pstack Laziness Protocol). Do nothing else.

## The finding (proved by the checker, wrong-silently)
In `Split.java`, the segment that writes a procedure call stores the receiver in the frame without
checking it (`self.Lock_add_self := self.l; ...push...; self.pc := 'A'`). When the receiver is
undefined, the generated spec enters the procedure and the process then sticks at the callee's
first label. USE instead fails the step and undoes it: `step Inc1` prints
`Error: The value of expression 'self.l' is undefined. The step of Inc1 is undone.` and the
process stays at its label. TLC reports no error. Under U9a (callee without a label, run inline)
the whole step fails, which matches USE.
Toy: `$SCRATCH/u9b/review-1/t/nul.use` (and `nul9a.use`, the U9a reading). Commands the checker
ran: `tlaops model`, then `tlc2.TLC -dump graph -config UseOps.cfg UseOps`. Generated spec today:
2 states, a state with `pc = "A"` and a non-empty stack. Expected: 1 state, pc only `"S"`, as USE.

## Do
1. Make the call segment fail (not enabled) when the receiver is undefined, the way an inline call
   on an undefined receiver already fails. One fail branch or one guard.
2. Add the undefined-receiver toy to `analysis/phase-s/run-u9b.sh`, asserting that USE, the
   generated spec and (if cheap) a PlusCal judge agree: the process never leaves its label. The
   assertion must fail on today's 3cdf991 (show it once) and pass after the fix.
3. Rerun `run-u9b.sh`, `run-u9a.sh` and `run-await.sh` (each under
   `flock $SCRATCH/fork.lock`). All exit 0. Delete their output folders once they pass.
4. One commit on `u9b-translator`, ending with only
   `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Append one 8-field D2 row to
   `tla-protocol-log.tsv`. Do not push.

Env: `source $SCRATCH/s3env.sh`. Keep line endings. If a run script patches a line that
`Split.java` now holds twice, rename your copy (this happened twice in the unit).

Report: each step with its command and exit code, the state counts, and the commit.

Budget: $3
