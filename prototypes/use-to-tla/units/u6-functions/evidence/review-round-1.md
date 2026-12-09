# U6 tla-reviewer, round 1

Worktree commit 8e5ceeb. `forklock analysis/phase-s/run-u6.sh review-1/run` printed `U6 OK` (log: review-1/run.log).
Edge models and commands: review-1/edge/*.use, *.cmd, g-*/ (each generated with `tlaops model`, then
`java -cp $TLA2TOOLS tlc2.TLC -workers 1 -config UseOps.cfg UseOps`).

1. blocking, wrong-with-error. Translator.java, `case "functions"` (line ~920). The size guard
   `Cardinality(t) ^ Cardinality(s) > 65536` evaluates `0^0` when both sets are empty. USE gives
   `Set{Map{}}`; TLC stops. Claim 4 is false for this case, and its check (FunSet.tla line 22,
   `ASSUME [{} -> {}] = {<<>>}`) tests bare TLA+, not the generated guard, so it cannot fail on it.
   Proof: edge/e00.use, inv `Set{1}->excluding(1)->functions(Set{'a'}->excluding('a'))->size() = 1`.
   USE: `-> true`, `checking invariant (1) Sys::c: OK.` TLC: `Error: 0^0 is undefined.`
   Smallest fix: `IF a_s # {} /\ Cardinality(t) ^ Cardinality(s) > 65536 THEN Assert(...)`.
   Not silent, but the claim is false and the unit's check is blind to it.
2. wrong-with-error, not blocking. Same guard: with |s| = 32 and |t| = 2, TLC stops with
   `Overflow when computing 2^32`, not the Assert message. USE: `Could not evaluate. functions() ...
   2^32 elements; the limit is 65536`. Explicit both ways, so claim 3 holds; only the message differs.
   Proof: edge/ovf.use.
3. weak-check, not blocking. Claim 3 is checked only by a regex on the generated text (run-u6.sh
   step 2) and by bare-TLA+ ASSUME 11. No run puts Undef or the limit through the generated spec.
   My runs show both agree: edge/und (undefined in s, in t, and ->exists over it: USE null/FAILED,
   TLC violated), edge/big (2^17: USE N/A with error, TLC Assert), edge/lim (2^16: both true).
4. weak-check, not blocking. Judge FunSet.tla: `Init == pc \in Funs`, `Next == pc' \in Funs`.
   It does not model USE's start at Map{1|->'a',2|->'a'} or the step guarded by ->includes. The
   comparison holds only on the projected set of reachable (pc, firstA) pairs. It catches both
   mutants (run.log: less, member violated; partial, total violated), but not a transition-level
   difference that keeps the reachable set. Inferred, not run.
5. style. playbooks/tla.md rule 25 covers `[S -> T]` but no rule says TLC's `^` raises
   `0^0 is undefined` and `Overflow when computing 2^32`. Proof: edge/E.tla with
   `ASSUME PrintT(0^0)` and `ASSUME PrintT(2^32 > 65536)`.

Agreeing results: e01 (empty domain, size 1), e10 (empty range, isEmpty), OrderedSet arguments are
refused by USE's type check, `->collect` and `->any` over the set agree.

BLOCKING: 1
